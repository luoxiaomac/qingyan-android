// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

// Created only by the download button. No access to the editor, keyboard or user data.
final class PackDownload {
    interface Progress { void update(long bytes, long total); }
    static final class Failure extends IOException {
        Failure(String reason) { super(reason); }
    }
    PackDownload next;
    final boolean grammar,neural,onnx;
    private final URI[] sources;
    private final String expected;
    private volatile HttpURLConnection connection;
    private volatile boolean cancelled, committing;

    PackDownload(String url, String sha) throws Failure {
        this(new String[]{url}, sha);
    }

    PackDownload(String[] urls, String sha) throws Failure {
        if (urls==null || urls.length==0) throw new Failure("请填写有效的 HTTPS 直链");
        sources = new URI[urls.length];
        boolean isGrammar=false, isNeural=false, isOnnx=false;
        for (int i=0; i<urls.length; i++) {
            if (urls[i]==null) throw new Failure("请填写有效的 HTTPS 直链");
            URI uri;
            try {
                uri = URI.create(urls[i].trim());
            } catch (IllegalArgumentException badLink) {
                throw new Failure("请填写有效的 HTTPS 直链");
            }
            checkLink(uri);
            String path = uri.getPath().toLowerCase(Locale.ROOT);
            boolean g = path.endsWith(".gram");
            boolean n = path.endsWith(".safetensors");
            boolean o = path.endsWith(".onnx");
            if (!g && !n && !o && !path.endsWith(".qyd"))
                throw new Failure("链接路径需以 .qyd、.gram、.safetensors 或 .onnx 结尾");
            if (i==0) { isGrammar=g; isNeural=n; isOnnx=o; }
            else if (g!=isGrammar || n!=isNeural || o!=isOnnx) throw new Failure("镜像地址文件类型不一致");
            sources[i] = uri;
        }
        grammar = isGrammar;
        neural = isNeural;
        onnx = isOnnx;
        expected = sha.trim();
        if (!expected.isEmpty() && !expected.matches("[0-9a-fA-F]{64}"))
            throw new Failure("SHA-256 应为 64 位十六进制字符");
    }

    private static void checkLink(URI uri) throws Failure {
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost()==null ||
                uri.getRawUserInfo()!=null || uri.getPort()>65535)
            throw new Failure("仅支持 HTTPS 直链和 HTTPS 跳转");
    }

    boolean cancelled() { return cancelled; }
    boolean cancellable() { return !cancelled && !committing; }

    synchronized void cancel() {
        if (!cancellable()) return;
        cancelled = true;
        if(next!=null) next.cancel();
        HttpURLConnection active = connection;
        // Some implementations block inside disconnect while the socket is reading.
        if (active != null) new Thread(active::disconnect,"pack-cancel").start();
    }
    void checkCancelled() throws Failure {
        if (cancelled) throw new Failure("下载已取消");
    }
    // Never acknowledge a cancellation after the transaction has entered its rename.
    synchronized void beginCommit() throws Failure {
        checkCancelled();
        committing = true;
    }

    void fetch(File target, long limit, Progress progress) throws IOException {
        IOException lastError = null;
        for (int i=0; i<sources.length; i++) {
            checkCancelled();
            boolean hasMore = i + 1 < sources.length;
            try {
                fetchOne(sources[i], target, limit, progress, hasMore ? 7000 : 12000);
                return;
            } catch (IOException err) {
                if (cancelled) throw new Failure("下载已取消");
                target.delete();
                lastError = err;
            }
        }
        throw lastError != null ? lastError : new Failure("下载失败");
    }

    private void fetchOne(URI start, File target, long limit, Progress progress, int connectTimeoutMs) throws IOException {
        URI uri = start;
        for (int redirects=0; redirects<=5; ++redirects) {
            checkCancelled();
            checkLink(uri);
            HttpURLConnection http = (HttpURLConnection)uri.toURL().openConnection();
            connection = http;
            try {
                http.setInstanceFollowRedirects(false);
                http.setUseCaches(false);
                http.setConnectTimeout(connectTimeoutMs);
                http.setReadTimeout(15000);
                http.setRequestProperty("Accept-Encoding","identity");
                checkCancelled();
                int status = http.getResponseCode();
                if (status==301 || status==302 || status==303 || status==307 || status==308) {
                    String next = http.getHeaderField("Location");
                    if (next==null) throw new Failure("下载地址跳转无效");
                    try { uri = uri.resolve(next); }
                    catch (IllegalArgumentException e) { throw new Failure("下载地址跳转无效"); }
                    continue;
                }
                if (status!=200) throw new Failure("下载失败，HTTP " + status);
                stream(http,target,limit,progress);
                return;
            } finally {
                connection = null;
                http.disconnect();
            }
        }
        throw new Failure("下载地址跳转过多");
    }

    private void stream(HttpURLConnection http, File target, long limit, Progress progress) throws IOException {
        long total = http.getContentLengthLong();
        if (total>limit) throw new Failure("文件超过大小限制");
        MessageDigest sha = null;
        if (!expected.isEmpty()) {
            try { sha = MessageDigest.getInstance("SHA-256"); }
            catch (NoSuchAlgorithmException e) { throw new Failure("无法校验 SHA-256"); }
        }
        long bytes=0, last=0;
        byte[] block = new byte[65536];
        checkCancelled();
        try (InputStream in=http.getInputStream(); FileOutputStream out=new FileOutputStream(target)) {
            for (int n; (n=in.read(block))!=-1;) {
                checkCancelled();
                if (n==0 || n>limit-bytes || (total>=0 && n>total-bytes)) throw new Failure("文件异常或超过大小限制");
                if (!neural && !onnx && bytes==0 && block[0]!=(grammar ? 'R' : 'Q'))
                    throw new Failure("内容与文件类型不符");
                out.write(block,0,n);
                if (sha!=null) sha.update(block,0,n);
                bytes+=n;
                long now=System.nanoTime();
                if (last==0 || now-last>=100_000_000L) {
                    progress.update(bytes,total);
                    last=now;
                }
            }
            checkCancelled();
            if (bytes==0 || (total>=0 && total!=bytes)) throw new Failure("文件不完整");
            if (sha!=null) {
                byte[] hash=sha.digest();
                for(int i=0;i<hash.length;i++)
                    if ((hash[i]&255)!=Integer.parseInt(expected.substring(i*2,i*2+2),16))
                        throw new Failure("SHA-256 校验失败");
            }
            out.getFD().sync();
            progress.update(bytes,bytes);
        }
    }
}
