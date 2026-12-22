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
    int size() {
        lock.readLock().lock();
        try { return handle==0 ? 0 : count(handle); }
        finally { lock.readLock().unlock(); }
    }
    private static native String[] segments(long handle, int offset, int[] spans, String sound);
    static final class Page {
        final int[] spans = new int[17];
        final String[] items;
        Page(long session, int offset, String sound) {
            spans[0]=-1;
            String[] list=session==0 ? null : segments(session,offset,spans,sound);
            items=list==null ? new String[0] : list;
        }
        int next() { return spans[0]; }
        int count() { return items.length/2; }
        String word(int i) { return items[i*2]; }
        String spelling(int i) { return items[i*2+1]; }
        int length(int i) { return spans[i+1]; }
    }
    Page page(int offset) { return page(offset,null); }
    Page page(int offset,String sound) {
        lock.readLock().lock();
        try { return new Page(handle,offset,sound); }
        finally { lock.readLock().unlock(); }
    }
    private static native void release(long handle);
    private static native String[] decode(long handle, boolean digits, String raw, String pinned, boolean contextual,long history,int[] scores);

    private static native String[] syllables(long handle,boolean segmentOnly);
    private static native String[] repair(long handle,String raw,String edges,boolean fuzzy);
    private static native String[] repairSentence(long handle,boolean digits,String raw,String edges,int[] deltas);
    String[] alternative(String raw,String edges,boolean fuzzy) {
        lock.readLock().lock();
        try { return handle==0 ? null : repair(handle,raw,edges,fuzzy); }
        finally { lock.readLock().unlock(); }
    }
    String[] repairSentence(boolean digits,String raw,String edges,int[] deltas) {
        lock.readLock().lock();
        try { return handle==0 ? null : repairSentence(handle,digits,raw,edges,deltas); }
        finally { lock.readLock().unlock(); }
    }
    String lookupTop(boolean digits,String raw) {
        lock.readLock().lock();
        try {
            if(handle==0) return null;
            String[] list=lookup(handle,digits,raw);
            // lookup returns one BMP character followed by its reading.
            return list!=null && list.length>0 ? list[0].substring(0,1) : null;
        } finally { lock.readLock().unlock(); }
    }
    private static native String[] lookup(long handle,boolean digits,String raw);
    String[] variants(boolean digits,String raw) {
        lock.readLock().lock();
        try { return handle==0 ? null : lookup(handle,digits,raw); }
        finally { lock.readLock().unlock(); }
    }
    private static native boolean moreThan(long handle, int count);
    boolean hasAlternatives(int count) {
        lock.readLock().lock();
        try { return handle!=0 && moreThan(handle, count); }
        finally { lock.readLock().unlock(); }
    }
    String[] nextSyllables() { return nextSyllables(false); }
    String[] nextSyllables(boolean segmentOnly) {
        lock.readLock().lock();
        try {
            String[] items = handle==0 ? null : syllables(handle,segmentOnly);
            return items == null ? new String[0] : items;
        } finally { lock.readLock().unlock(); }
    }

    // Only the last four confirmed characters in the current composition.
    // The editor's surrounding text never crosses this API.
    static final class Request {
        final boolean digits;
        final String raw, pinned;
        final long history;
        volatile String[] completed;
        volatile int[] scores;
        Request(boolean digits,String raw,String pinned,long history) {
            this.digits=digits;
            this.raw=raw;
            this.pinned=pinned;
            this.history=history;
        }
    }
    private final java.util.concurrent.locks.ReentrantReadWriteLock lock =
            new java.util.concurrent.locks.ReentrantReadWriteLock();
    private volatile long handle;
    private long context;
    private Request request;
    private int[] latestScores=new int[0];
    Request request() { return request; }
    int[] scores() { return latestScores; }
    void context(String prefix,String edited) {
        context=0;
        if(!model) return;
        for(String part:new String[]{prefix,edited}) {
            for(int i=Math.max(0,part.length()-4);i<part.length();i++) {
                char ch=part.charAt(i);
                if(ch<0x4e00 || ch>0x9fff) { context=0; continue; }
                context=(context<<15)|(ch-0x4dff);
            }
        }
        context&=0x0fffffffffffffffL;
    }
    String[] rank(Request r) {
        lock.readLock().lock();
        try {
            if(handle==0) return null;
            int[] values=new int[16];
            String[] items=decode(handle,r.digits,r.raw,r.pinned,true,r.history,values);
            r.scores=items==null ? null : java.util.Arrays.copyOf(values,items.length/2);
            return items;
        } finally { lock.readLock().unlock(); }
    }
    String[] suggest(boolean digits, String raw, String pinned) {
        request=model && !raw.isEmpty() ? new Request(digits,raw,pinned,context) : null;
        context=0;
        lock.readLock().lock();
        try {
            int[] values=new int[16];
            String[] items = handle==0 ? null : decode(handle, digits, raw, pinned,false,0,values);
            latestScores=items==null ? new int[0] : java.util.Arrays.copyOf(values,items.length/2);
            return items == null ? new String[0] : items;
        } finally { lock.readLock().unlock(); }
    }
    @Override public void close() {
        long h;
        lock.writeLock().lock();
        try {
            h = handle;
            handle = 0;
        } finally { lock.writeLock().unlock(); }
        if (h != 0) release(h);
    }
}
