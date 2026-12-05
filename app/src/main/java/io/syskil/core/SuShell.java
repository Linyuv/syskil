package io.syskil.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** {@link Shell} backed by Magisk / KernelSU / APatch {@code su -c}. */
public final class SuShell implements Shell {

    private static final int TIMEOUT_S = 20;

    @Override
    public Result exec(String script) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(List.of(RootManager.SU, "sh", "-c", script));
        pb.redirectErrorStream(false);
        Process p = pb.start();
        p.getOutputStream().close(); // su has nothing to read from us
        try (InputStream out = p.getInputStream(); InputStream err = p.getErrorStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            ByteArrayOutputStream e = new ByteArrayOutputStream();
            /* Drain both pipes concurrently-ish: read err on a thread to avoid
             * a full stderr pipe blocking the child. */
            Thread drainErr = new Thread(() -> copy(err, e));
            drainErr.setDaemon(true);
            drainErr.start();
            copy(out, o);
            boolean done = p.waitFor(TIMEOUT_S, TimeUnit.SECONDS);
            if (!done) {
                p.destroyForcibly();
                throw new IOException("su timed out");
            }
            drainErr.join(2000);
            return new Result(p.exitValue(), o.toString(StandardCharsets.UTF_8.name()),
                    e.toString(StandardCharsets.UTF_8.name()));
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException(ie);
        }
    }

    @Override
    public byte[] cat(String path) throws IOException {
        /* Base64 over the command line so binary data survives any su
         * implementation; cat exits 2 for a missing file and we map it to null. */
        Result r = exec("if [ -f " + RuleStore.quote(path) + " ]; then base64 " + RuleStore.quote(path)
                + "; else echo '@@missing@@'; fi");
        if (!r.ok()) throw new IOException("cat failed: " + r);
        if (r.out.trim().equals("@@missing@@")) return null;
        try {
            return Base64.getMimeDecoder().decode(r.out);
        } catch (IllegalArgumentException e) {
            throw new IOException("bad base64 from device", e);
        }
    }

    private static void copy(InputStream in, ByteArrayOutputStream out) {
        byte[] buf = new byte[8192];
        try {
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (IOException ignored) {
        }
    }

    /** Cheap root probe: {@code id} must print uid=0. */
    public static boolean isRoot() {
        try {
            Result r = new SuShell().exec("id -u");
            return r.ok() && r.out.trim().equals("0");
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean fileExists(String path) {
        return new File(path).exists();
    }
}
