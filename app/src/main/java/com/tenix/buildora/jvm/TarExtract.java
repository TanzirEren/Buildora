package com.tenix.buildora.jvm;

import org.tukaani.xz.XZInputStream;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Extracts .tar.xz (or .tar) archives. Android has no xz decoder, so the pure-Java xz-java (0BSD) is bundled.
 * Handles ustar, GNU long names and pax path headers. Rejects entries that would leave the target folder.
 * Symbolic links are written as copies of their target (done after all files exist; the JRE only links license files).
 */
public final class TarExtract {

    public interface Progress { void onBytes(long done, long total); }

    private TarExtract() { }

    public static int extract(File archive, File dest, Progress p) throws IOException {
        InputStream raw = new BufferedInputStream(new FileInputStream(archive), 1 << 16);
        InputStream in = archive.getName().endsWith(".xz") ? new XZInputStream(raw, 64 * 1024 * 1024) : raw;
        try {
            return extract(in, dest, archive.length(), p);
        } finally {
            in.close();
        }
    }

    static int extract(InputStream in, File dest, long total, Progress p) throws IOException {
        dest.mkdirs();
        String canonDest = dest.getCanonicalPath() + File.separator;
        byte[] h = new byte[512];
        String longName = null, paxPath = null;
        int files = 0;
        long done = 0;
        List<String[]> links = new ArrayList<>();
        while (true) {
            if (!readFully(in, h)) break;
            boolean zero = true;
            for (byte b : h) if (b != 0) { zero = false; break; }
            if (zero) break;
            String name = str(h, 0, 100);
            long size = num(h, 124, 12);
            char type = (char) (h[156] == 0 ? '0' : h[156]);
            String link = str(h, 157, 100);
            String magic = str(h, 257, 6);
            if (magic.startsWith("ustar")) {
                String prefix = str(h, 345, 155);
                if (!prefix.isEmpty()) name = prefix + "/" + name;
            }
            if (type == 'L') { longName = new String(readN(in, size), StandardCharsets.UTF_8).replace("\0", ""); skipPad(in, size); continue; }
            if (type == 'x' || type == 'g') {
                String pax = new String(readN(in, size), StandardCharsets.UTF_8);
                skipPad(in, size);
                if (type == 'x') paxPath = paxValue(pax, "path");
                continue;
            }
            if (paxPath != null) { name = paxPath; paxPath = null; }
            if (longName != null) { name = longName; longName = null; }
            while (name.startsWith("./")) name = name.substring(2);
            if (name.isEmpty() || name.equals(".")) { skip(in, size + pad(size)); continue; }
            File out = new File(dest, name);
            if (!(out.getCanonicalPath() + File.separator).startsWith(canonDest) && !(out.getCanonicalPath() + File.separator).equals(canonDest))
                throw new IOException("Unsafe path in archive: " + name);
            if (type == '5') {
                out.mkdirs();
            } else if (type == '2' || type == '1') {
                links.add(new String[]{name, link, type == '2' ? "s" : "h"});
            } else if (type == '0' || type == '7') {
                File parent = out.getParentFile();
                if (parent != null) parent.mkdirs();
                try (OutputStream os = new FileOutputStream(out)) {
                    byte[] buf = new byte[65536];
                    long left = size;
                    while (left > 0) {
                        int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                        if (n < 0) throw new EOFException("Archive is truncated");
                        os.write(buf, 0, n);
                        left -= n;
                    }
                }
                skip(in, pad(size));
                files++;
                if ((modeBits(h) & 0111) != 0) out.setExecutable(true, false);
            } else {
                skip(in, size + pad(size));
            }
            done += size;
            if (p != null) p.onBytes(done, total);
        }
        for (String[] l : links) {
            File out = new File(dest, l[0]);
            File target = l[2].equals("s") ? new File(out.getParentFile(), l[1]) : new File(dest, l[1]);
            String c = target.getCanonicalPath();
            if (!c.startsWith(canonDest)) throw new IOException("Unsafe link in archive: " + l[0]);
            if (target.isFile()) {
                File parent = out.getParentFile();
                if (parent != null) parent.mkdirs();
                com.tenix.buildora.core.FileUtil.copyFile(target, out);
                files++;
            }
        }
        return files;
    }

    private static int modeBits(byte[] h) { return (int) num(h, 100, 8); }

    private static String paxValue(String pax, String key) {
        int i = 0;
        while (i < pax.length()) {
            int sp = pax.indexOf(' ', i);
            if (sp < 0) break;
            int len;
            try { len = Integer.parseInt(pax.substring(i, sp)); } catch (NumberFormatException e) { break; }
            String rec = pax.substring(sp + 1, Math.min(pax.length(), i + len)).trim();
            if (rec.startsWith(key + "=")) return rec.substring(key.length() + 1);
            i += Math.max(len, 1);
        }
        return null;
    }

    private static String str(byte[] b, int off, int len) {
        int e = off;
        while (e < off + len && b[e] != 0) e++;
        return new String(b, off, e - off, StandardCharsets.UTF_8);
    }

    private static long num(byte[] b, int off, int len) {
        if ((b[off] & 0x80) != 0) {                      // base-256 (GNU) for very large values
            long v = b[off] & 0x7f;
            for (int i = 1; i < len; i++) v = (v << 8) | (b[off + i] & 0xff);
            return v;
        }
        String s = str(b, off, len).trim();
        if (s.isEmpty()) return 0;
        return Long.parseLong(s, 8);
    }

    private static long pad(long size) { return (512 - (size % 512)) % 512; }

    private static boolean readFully(InputStream in, byte[] b) throws IOException {
        int o = 0;
        while (o < b.length) {
            int n = in.read(b, o, b.length - o);
            if (n < 0) return o != 0 ? fail("Archive is truncated") : false;
            o += n;
        }
        return true;
    }

    private static boolean fail(String m) throws IOException { throw new EOFException(m); }

    private static byte[] readN(InputStream in, long n) throws IOException {
        if (n > 1 << 20) throw new IOException("Archive header too large");
        byte[] b = new byte[(int) n];
        int o = 0;
        while (o < b.length) {
            int r = in.read(b, o, b.length - o);
            if (r < 0) throw new EOFException("Archive is truncated");
            o += r;
        }
        return b;
    }

    private static void skipPad(InputStream in, long size) throws IOException { skip(in, pad(size)); }

    private static void skip(InputStream in, long n) throws IOException {
        byte[] b = new byte[8192];
        while (n > 0) {
            int r = in.read(b, 0, (int) Math.min(b.length, n));
            if (r < 0) throw new EOFException("Archive is truncated");
            n -= r;
        }
    }
}
