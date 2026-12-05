package io.syskil.core;

/** Runs shell commands, normally through {@code su}. */
public interface Shell {
    Result exec(String script) throws java.io.IOException;

    /** Reads a file as root; null when the file does not exist. */
    byte[] cat(String path) throws java.io.IOException;

    final class Result {
        public final int code;
        public final String out;
        public final String err;

        public Result(int code, String out, String err) {
            this.code = code;
            this.out = out == null ? "" : out;
            this.err = err == null ? "" : err;
        }

        public boolean ok() {
            return code == 0;
        }

        @Override
        public String toString() {
            return "exit=" + code + (err.isEmpty() ? "" : " err=" + err.trim());
        }
    }
}
