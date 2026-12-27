package dev.ghzzz.watchcompat;

final class Entry {
    static final String PACKAGE = "com.spotify.music";
    static void log(String message) {}
    static void problem(String stage, Throwable error) { throw new AssertionError(stage, error); }
}
