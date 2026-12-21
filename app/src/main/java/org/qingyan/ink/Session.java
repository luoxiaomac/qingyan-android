// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

final class Session implements AutoCloseable {
    static { System.loadLibrary("ink"); }
    static synchronized native boolean install(int fd, long offset, long size);
    private static native long open(String path,String grammar);
    private static native int count(long handle);
    // The IME can collect keys before the first background mapping completes.
    static Session empty() { return new Session(0,false); }
    Session() { this(null); }
    private final boolean model;
    Session(String path) { this(path,null); }
    Session(String path,String grammar) {
        this(open(path,grammar),grammar!=null);
    }
    private Session(long handle,boolean withModel) {
        this.handle=handle;
        model=withModel && handle!=0;
    }
    boolean ready() { return handle!=0; }
    boolean hasModel() { return model; }
    int size() { return count(handle); }
    private static native String[] segments(long handle, int offset, int[] spans, String sound);
    static final class Page {
        final int[] spans = new int[17];
        final String[] items;
        Page(long session, int offset, String sound) {
            spans[0]=-1;
            String[] list=segments(session,offset,spans,sound);
            items=list==null ? new String[0] : list;
        }
        int next() { return spans[0]; }
        int count() { return items.length/2; }
        String word(int i) { return items[i*2]; }
        String spelling(int i) { return items[i*2+1]; }
        int length(int i) { return spans[i+1]; }
    }
    Page page(int offset) { return page(offset,null); }
    Page page(int offset,String sound) { return new Page(handle,offset,sound); }
    private static native void release(long handle);
    private static native String[] decode(long handle, boolean digits, String raw, String pinned, boolean contextual,long history);

    private static native String[] syllables(long handle,boolean segmentOnly);
    private static native String[] repair(long handle,String raw,String edges,boolean fuzzy);
    String[] alternative(String raw,String edges,boolean fuzzy) {
        return repair(handle,raw,edges,fuzzy);
    }
    private static native String[] lookup(long handle,boolean digits,String raw);
    String[] variants(boolean digits,String raw) { return lookup(handle,digits,raw); }
    private static native boolean moreThan(long handle, int count);
    boolean hasAlternatives(int count) { return moreThan(handle, count); }
    String[] nextSyllables() { return nextSyllables(false); }
    String[] nextSyllables(boolean segmentOnly) {
        String[] items = syllables(handle,segmentOnly);
        return items == null ? new String[0] : items;
    }

    // Only the last four confirmed characters in the current composition.
    // The editor's surrounding text never crosses this API.
    static final class Request {
        final boolean digits;
        final String raw, pinned;
        final long history;
        volatile String[] completed;
        Request(boolean digits,String raw,String pinned,long history) {
            this.digits=digits;
            this.raw=raw;
            this.pinned=pinned;
            this.history=history;
        }
    }
    private long handle, context;
    private Request request;
    Request request() { return request; }
    void context(String prefix,String edited) {
        context=0;
        if(!model) return;
        for(String part:new String[]{prefix,edited}) {
            for(int i=Math.max(0,part.length()-4);i<part.length();i++)
                context=(context<<15)|(part.charAt(i)-0x4dff);
        }
        context&=0x0fffffffffffffffL;
    }
    String[] rank(Request r) {
        return decode(handle,r.digits,r.raw,r.pinned,true,r.history);
    }
    String[] suggest(boolean digits, String raw, String pinned) {
        request=model && !raw.isEmpty() ? new Request(digits,raw,pinned,context) : null;
        context=0;
        String[] items = decode(handle, digits, raw, pinned,false,0);
        return items == null ? new String[0] : items;
    }
    @Override public void close() {
        release(handle);
        handle = 0;
    }
}
