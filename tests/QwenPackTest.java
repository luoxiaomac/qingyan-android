// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;
import java.io.*;
import java.nio.file.*;
import java.util.HexFormat;
public final class QwenPackTest {
    static QwenPack converter()throws IOException{
        byte[] rows=HexFormat.of().parseHex(Files.readString(Path.of("offline-asr/qwen/rows.txt")).replaceAll("\\s",""));
        return new QwenPack(new ByteArrayInputStream(rows));
    }
    public static void main(String[] args)throws Exception{
        QwenPack pack=converter();
        try {
            pack.convert(new ByteArrayInputStream(new byte[5354496]),OutputStream.nullOutputStream());
            throw new AssertionError("unexpected model accepted");
        }catch(PackDownload.Failure expected){}
        if(args.length==0)return;
        try(InputStream in=Files.newInputStream(Path.of(args[0]))){
            pack.convert(in,OutputStream.nullOutputStream());
        }
        System.out.println("Q8 input and 73728-row output match pinned SHA-256 values");
    }
}
