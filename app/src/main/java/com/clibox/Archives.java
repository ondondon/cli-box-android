package com.clibox;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.tukaani.xz.XZInputStream;

/** Only copy named regular files. Never materialize archive paths, links or device files. */
final class Archives {
    static final int MB = 1024 * 1024;
    static void check(boolean ok, String reason) throws IOException {
        if (!ok) throw new IOException(reason);
    }
    static void copy(InputStream in, OutputStream out, long count) throws IOException {
        byte[] buf = new byte[65536];
        while (count > 0) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            int n = in.read(buf, 0, (int)Math.min(count, buf.length));
            if (n <= 0) throw new EOFException("安裝包不完整");
            if (out != null) out.write(buf, 0, n);
            count -= n;
        }
    }
    static String field(byte[] b, int off, int len) {
        int i = 0;
        while (i < len && b[off+i] != 0) i++;
        return new String(b, off, i, StandardCharsets.US_ASCII).trim();
    }
    static void deb(File archive, Map<String,File> selected) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(archive)))) {
            byte[] head = new byte[60];
            in.readFully(head,0,8);
            check(field(head,0,8).equals("!<arch>"), "DEB 格式不符");
            for (int i=0; i<6; i++) {
                in.readFully(head);
                int len = Integer.parseInt(field(head,48,10));
                check(len>0 && len<4*MB, "DEB 大小不符");
                if (field(head,0,16).replaceFirst("/$","").equals("data.tar.xz")) {
                    try (InputStream data = new XZInputStream(in, 65536)) {
                        tar(data, selected, 16L*MB);
                    }
                    return;
                }
                copy(in, null, len+(len%2));
            }
            throw new IOException("DEB 資料遺失");
        }
    }
    static void tgz(File archive, Map<String,File> selected) throws IOException {
        try (InputStream in = new GZIPInputStream(new FileInputStream(archive),65536)) {
            tar(in, selected, 1100L*MB);
        }
    }
    static void tar(InputStream in, Map<String,File> selected, long limit) throws IOException {
        Map<String,File> left = new HashMap<>(selected);
        byte[] h = new byte[512];
        DataInputStream data = new DataInputStream(in);
        for (int i=0; i<24000 && !left.isEmpty(); i++) {
            data.readFully(h);
            if (h[0]==0) break;
            String name = field(h,0,100);
            if (name.startsWith("./")) name=name.substring(2);
            long size = Long.parseLong(field(h,124,12),8);
            check(size>=0 && size<=limit, "解壓大小超出限制");
            limit-=size;
            File target = left.remove(name);
            if (target==null) copy(data,null,size);
            else {
                check((h[156]==0 || h[156]=='0') && size>0, "不是普通檔案");
                File parent = target.getParentFile();
                check((parent.isDirectory() || parent.mkdirs()) && target.createNewFile(), "未能建立安裝檔");
                try (FileOutputStream out = new FileOutputStream(target)) {
                    copy(data,out,size);
                    out.getFD().sync();
                }
                check(target.setExecutable(true,true), "未能設定執行權限");
            }
            copy(data,null,(512-size%512)%512);
        }
        check(left.isEmpty(), "上游安裝包結構有變，已停止安裝");
    }
}
