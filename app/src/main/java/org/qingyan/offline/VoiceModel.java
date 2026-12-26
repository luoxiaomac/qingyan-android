// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.offline;

/** Stable on-disk names, vocabulary and hashes. Shared across the two processes. */
public enum VoiceModel {
    SENSE("SenseVoice", "model.int8.onnx", "tokens.txt", 25055, 228,
            "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51"),
    PARA("Paraformer", "paraformer.int8.onnx", "para-tokens.txt", 8404, 232,
            "f36a0433bcf096bd6d6f11b80a3ac8bed110bdca632fe0d731df8d1a84475945"),
    QWEN("Qwen", "qwen-73728.gguf", "", 73728, 719,
            "81e547279a654472fd0de1ca4e8f45699e8fc341ae64ff1d23bc37188d053792");

    public final String label, file, vocabulary, sha;
    public final int size, mib;
    VoiceModel(String label, String file, String vocabulary, int size, int mib, String sha) {
        this.label=label;
        this.file=file;
        this.vocabulary=vocabulary;
        this.size=size;
        this.mib=mib;
        this.sha=sha;
    }

    public static VoiceModel verified(String hash) {
        for (VoiceModel model:values()) if (model.sha.equalsIgnoreCase(hash)) return model;
        return null;
    }

    // Paraformer predicts one token per position. Keep repeated words and join BPE pieces.
    static String text(String[] tokens,int[] ids,boolean para) {
        StringBuilder result=new StringBuilder();
        boolean continuing=false, latin=false;
        for(int id:ids) {
            String s=tokens[id];
            if(s.isEmpty())continue;
            if(!para) { result.append(s); continue; }
            boolean part=s.endsWith("@@");
            boolean ascii=s.charAt(0)<128;
            if(result.length()>0 && (ascii || latin) && !(continuing && ascii)
                    && !s.startsWith("'") && !s.equals("n't")) result.append(' ');
            result.append(s,0,s.length()-(part?2:0));
            continuing=part;
            latin=ascii;
        }
        return result.toString().trim();
    }
}
