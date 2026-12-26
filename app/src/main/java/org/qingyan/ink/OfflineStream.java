// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.function.Consumer;

/** Confined to the IME thread. Each engine call sees an ordinary <=15s utterance.
 * A busy decoder coalesces previews, but never drops a completed audio segment. */
final class OfflineStream {
    interface Decoder { void run(byte[] pcm, Consumer<String> callback); }
    static final int LIMIT = 60 * 32000;
    private static final int FRAME = 320; // 10 ms signed mono PCM16
    private static final int LONG_FRAMES = 720;
    private static final int WINDOW = 1380;
    private final byte[] audio = new byte[WINDOW * FRAME + 1280];
    private final int[] energy = new int[WINDOW + 4];
    interface ModeDecoder {
        void run(byte[] pcm, boolean itn, boolean finalPart, StringBuilder clues, Consumer<String> callback);
    }
    private final StringBuilder alternatives;
    private StringBuilder latestClues;
    private final Runnable interruptPreview;
    private int previewEnd = -1, previewEpoch;
    private final ModeDecoder decoder;
    private final boolean longItn;
    private final Consumer<String> preview, result;
    private static final class Segment {
        final byte[] pcm;
        final boolean forced;
        final String preview;
        Segment(byte[] pcm, boolean forced, String preview) {
            this.pcm = pcm; this.forced = forced; this.preview = preview;
        }
    }
    private final ArrayDeque<Segment> sealed = new ArrayDeque<>();
    private int previewSound;
    private int used, frames, total, generation, next = 52, decoded = -1, quiet, level, lastSound;
    private boolean busy, ending, stopped;
    private String latest, fixed = "", previous = "", shown = "";

    OfflineStream(Decoder decoder, Consumer<String> preview, Consumer<String> result) {
        this((pcm, itn, finalPart, clues, callback) -> decoder.run(pcm, callback), false, null, null, preview, result);
    }

    OfflineStream(ModeDecoder decoder, boolean longItn, StringBuilder alternatives, Runnable interruptPreview,
                  Consumer<String> preview, Consumer<String> result) {
        this.alternatives = alternatives;
        this.interruptPreview = interruptPreview;
        this.longItn = longItn;
        this.decoder = decoder;
        this.preview = preview;
        this.result = result;
    }

    // Previews keep literal spellings. Every final, including short commands,
    // reruns with ITN when the setting is on, even if the PCM matches the last preview.
    private boolean formatFinal() { return longItn; }

    void accept(byte[] block) {
        if (stopped || ending) return;
        if (block.length > 1280 || total + block.length > LIMIT) { complete(null); return; }
        total += block.length;
        System.arraycopy(block, 0, audio, used, block.length);
        used += block.length;
        while ((frames + 1) * FRAME <= used) {
            int sum = 0;
            for (int k = frames * FRAME; k < (frames + 1) * FRAME; k += 2)
                sum += Math.abs((audio[k + 1] << 8) | (audio[k] & 255));
            energy[frames] = sum / 160;
            observe(energy[frames++]);
            if (frames >= LONG_FRAMES && quiet >= 36 && lastSound > 0) {
                seal(frames - 18, false);
            } else if (frames >= WINDOW) {
                seal(valley(), true);
            }
        }
        pump();
    }

    private void observe(int e) {
        // Follow volume gradually, so an isolated click cannot set the floor.
        level += (e - level) / (e > level ? 8 : 100);
        if (e <= Math.max(12, level / 14)) quiet++;
        else { quiet = 0; lastSound = frames; }
    }

    private int valley() {
        // No clear pause. Prefer the lowest-energy 140 ms within the second
        // half, leaving enough audio on both sides for a complete decode.
        int best = Integer.MAX_VALUE, at = 720;
        for (int i = 720; i <= WINDOW - 80; i++) {
            int sum = 0;
            for (int j = i - 7; j < i + 7; j++) sum += energy[j];
            if (sum <= best) { best = sum; at = i; }
        }
        return at;
    }

    private void seal(int cut, boolean forced) {
        int bytes = cut * FRAME;
        sealed.add(new Segment(Arrays.copyOf(audio, bytes), forced, decoded<=bytes ? latest : null));
        used -= bytes;
        System.arraycopy(audio, bytes, audio, 0, used);
        frames -= cut;
        System.arraycopy(energy, cut, energy, 0, frames);
        lastSound = Math.max(0, lastSound - cut);
        quiet = Math.min(quiet, frames);
        previewSound = 0;
        generation++;
        previous = "";
        next = 52;
        decoded = -1;
        latest = null;
        latestClues = null;
    }

    // Only a segment actually used in the transcript may contribute clues.
    private void acceptClues(StringBuilder clues) {
        if (clues == null || clues.length() == 0 || alternatives.length() + clues.length() + 1 > 240) return;
        if (alternatives.length() > 0) alternatives.append('；');
        alternatives.append(clues);
    }

    void finish() {
        if (stopped || ending) return;
        ending = true;
        if (total < 3840 || (total & 1) != 0) { complete(null); return; }
        // A cut always leaves >=180ms of context. Never discard a final fragment.
        if (!formatFinal() && !busy && sealed.isEmpty() && decoded == used) {
            acceptClues(latestClues);
            complete(join(fixed, latest));
            return;
        }
        if (busy && previewEnd >= 0 && interruptPreview != null &&
                (previewEpoch != generation || previewEnd != used)) interruptPreview.run();
        if (used > 0) sealed.add(new Segment(Arrays.copyOf(audio, used), false, null));
        pump();
    }

    void cancel() {
        stopped = true;
        sealed.clear();
        previous = fixed = shown = "";
        latest = null;
        latestClues = null;
    }
    private void complete(String text) {
        cancel();
        result.accept(text);
    }

    private static String join(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return a + b;
        char left = a.charAt(a.length()-1), right = b.charAt(0);
        return left < 128 && right < 128 && Character.isLetter(left) && Character.isLetter(right)
                ? a + " " + b : a + b;
    }

    private void pump() {
        if (busy || stopped) return;
        boolean finalPart = !sealed.isEmpty();
        if (!finalPart && ending) { complete(fixed); return; }
        if (!finalPart && (frames < next || lastSound <= previewSound)) return;
        // Avoid spending a full inference on a quiet pause just before UP.
        // This gate affects previews only. Final decoding still gets every sample.
        if (!finalPart && frames >= 36) {
            int peak = 0;
            for (int i = frames - 36; i < frames; i++) peak = Math.max(peak, energy[i]);
            if (peak < 36) return;
        }
        int epoch = generation, end = used;
        Segment segment = finalPart ? sealed.remove() : null;
        boolean itn = finalPart && formatFinal();
        byte[] input = finalPart ? segment.pcm : Arrays.copyOf(audio, used & ~1);
        if (!finalPart) {
            previewSound = lastSound;
            // Throttle only after the first stable preview. A final pass is never gated.
            next = frames + (shown.isEmpty() ? 44 : frames < 320 ? 64 : frames < 720 ? 100 : 136);
        }
        busy = true;
        previewEnd = finalPart ? -1 : input.length;
        previewEpoch = epoch;
        StringBuilder clues = alternatives != null && (finalPart || !formatFinal()) ? new StringBuilder() : null;
        decoder.run(input, itn, finalPart, clues, text -> {
            if (stopped) return;
            busy = false;
            if (text == null) {
                // A failed speculative decode must not discard newer audio or a sealed final.
                if (finalPart) complete(null);
                else pump();
                return;
            }
            if (finalPart) {
                acceptClues(clues);
                if (itn) {
                    text = SpeechText.restorePreviewTerms(ending && sealed.isEmpty() ? latest : segment.preview, text);
                    // A forced valley may split a name. Do not invent a sentence boundary.
                    text = text.replaceAll("。{2,}", "。");
                    if (segment.forced) text = text.replaceFirst("[。，]+$", "");
                    if (text.matches("[。，！？、；]+")) text = "";
                }
                fixed = join(fixed, text);
                if (!ending && fixed.length() >= shown.length()) show(fixed);
            } else if (epoch == generation) {
                decoded = input.length;
                latest = text;
                latestClues = clues;
                if (ending && !formatFinal() && used == end && sealed.size() == 1 && input.length == used) {
                    acceptClues(clues);
                    sealed.clear(); // Same PCM already in flight when the user released.
                    fixed = join(fixed, text);
                } else if (!ending && !text.isEmpty()) {
                    int common = 0;
                    while (common < Math.min(previous.length(), text.length())
                            && previous.charAt(common) == text.charAt(common)) common++;
                    if (common > 0 && Character.isHighSurrogate(text.charAt(common-1))) common--;
                    // Keep the uncertain last character back. A revision of earlier
                    // text needs two matching passes, except at a sealed boundary.
                    int tentative = text.codePointCount(0,text.length()) == 1 ? text.length() : text.offsetByCodePoints(text.length(), -1);
                    String candidate = join(fixed, text.substring(0, tentative).trim());
                    if (!candidate.startsWith(shown)) candidate = join(fixed, text.substring(0, common).trim());
                    if (candidate.length() > shown.length() ||
                            (candidate.length() == shown.length() && common > 0)) show(candidate);
                    previous = text;
                }
            }
            pump();
        });
    }
    private void show(String s) {
        if (s.equals(shown)) return;
        shown = s;
        preview.accept(s);
    }
}
