package com.reawork.tftpatcher;

/** 同一进程内把生成好的 F2Z 固件包交回主界面，避免大字节数组走 Binder。 */
final class F2ZFirmwareHandoff {
    private static byte[] bytes;
    private static String name;
    private static String sha256;
    private static String summary;

    private F2ZFirmwareHandoff() {
    }

    static synchronized void put(byte[] firmware, String fileName, String hash, String effectSummary) {
        bytes = firmware == null ? null : firmware.clone();
        name = fileName;
        sha256 = hash;
        summary = effectSummary;
    }

    static synchronized Entry take() {
        if (bytes == null) return null;
        Entry entry = new Entry(bytes.clone(), name, sha256, summary);
        bytes = null;
        name = null;
        sha256 = null;
        summary = null;
        return entry;
    }

    static final class Entry {
        final byte[] bytes;
        final String name;
        final String sha256;
        final String summary;

        Entry(byte[] bytes, String name, String sha256, String summary) {
            this.bytes = bytes;
            this.name = name;
            this.sha256 = sha256;
            this.summary = summary;
        }
    }
}
