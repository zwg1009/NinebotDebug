package com.reawork.tftpatcher;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Locale;

public final class F2ZFirmwareGeneratorSelfTest {
    private static final int[] CONFIG_WORDS = {
            0x67be4, 0x67be8, 0x67bec, 0x67bf0, 0x67bf4,
            0x67bf8, 0x67bfc, 0x67c00, 0x67c04, 0x67c08,
            0x67c0c, 0x67c10, 0x67c14, 0x67c18, 0x67c1c,
            0x67c20, 0x67c24, 0x67c28, 0x67c2c, 0x67c30
    };

    private static int assertions;

    public static void main(String[] args) throws Exception {
        Path assets = args.length > 0
                ? Path.of(args[0])
                : Path.of("app/src/main/assets");
        byte[] base = Files.readAllBytes(assets.resolve(F2ZFirmwareGenerator.BASE_ASSET));
        require(base.length == F2ZFirmwareGenerator.BASE_SIZE, "base size");
        require(F2ZFirmwareGenerator.BASE_SHA256.equals(hex(sha256(base))), "base SHA-256");

        F2ZFirmwareGenerator.Result defaultResult = F2ZFirmwareGenerator.generate(
                base, new F2ZFirmwareGenerator.Config());
        require(defaultResult.bytes.length == 430160, "default package size");
        require(F2ZFirmwareGenerator.DEFAULT_ENCRYPTED_SHA256.equals(defaultResult.sha256),
                "documented default package SHA-256");
        verifyPlainImage(base, new NinebotTea().decrypt(defaultResult.bytes));

        F2ZFirmwareGenerator.Config custom = new F2ZFirmwareGenerator.Config();
        custom.parkingMode = 0;
        custom.parkingShift = 1;
        custom.parkingColor = 0x123456;
        custom.runningMode = 2;
        custom.runningShift = 5;
        custom.runningColor = 0xABCDEF;
        custom.displayEnabled = false;
        F2ZFirmwareGenerator.Result customResult = F2ZFirmwareGenerator.generate(base, custom);
        byte[] customPlain = new NinebotTea().decrypt(customResult.bytes);
        verifyPlainImage(base, customPlain);
        require(read32(customPlain, 0x67c0c) == packedWord(0, 0x123456),
                "parking mode and color");
        require(read32(customPlain, 0x67c14) == 1, "parking shift");
        require(read32(customPlain, 0x67c18) == packedWord(2, 0xABCDEF),
                "running mode and color");
        require(read32(customPlain, 0x67c20) == 5, "running shift");
        require(read32(customPlain, 0x67c24) == 0, "display setting");

        custom.runningEnabled = false;
        byte[] disabledRunning = new NinebotTea().decrypt(
                F2ZFirmwareGenerator.generate(base, custom).bytes);
        require(read32(disabledRunning, 0x67c18) == 0, "disabled running-light mode");
        require(read32(disabledRunning, 0x67c1c) == 0, "disabled running-light second color");
        require(read32(disabledRunning, 0x67c20) == 0, "disabled running-light shift");

        byte[] corruptBase = base.clone();
        corruptBase[0x200] ^= 1;
        expectFailure(SecurityException.class,
                () -> F2ZFirmwareGenerator.generate(corruptBase, custom), "corrupt base rejected");
        F2ZFirmwareGenerator.Config invalid = new F2ZFirmwareGenerator.Config();
        invalid.parkingShift = 6;
        expectFailure(IllegalArgumentException.class,
                () -> F2ZFirmwareGenerator.generate(base, invalid), "invalid shift rejected");

        System.out.println("F2ZFirmwareGeneratorSelfTest PASS (" + assertions + " assertions)");
    }

    private static void verifyPlainImage(byte[] base, byte[] image) throws Exception {
        require(image.length == base.length, "decrypted image size");
        require(new String(image, 0, 12, java.nio.charset.StandardCharsets.US_ASCII)
                .equals("RAW D3X2FCT\0"), "DIS container magic");
        int declaredSize = read32(image, 0x0c);
        require(declaredSize == 0x68c48, "declared image size");
        require(read32(image, 0x10) == crc32(image, 0x400, 0x400 + declaredSize),
                "container CRC");

        boolean[] allowed = new boolean[image.length];
        for (int i = 0; i < 4; i++) allowed[0x10 + i] = true;
        for (int offset : CONFIG_WORDS) {
            for (int i = 0; i < 4; i++) allowed[offset + i] = true;
        }
        for (int i = 0; i < image.length; i++) {
            if (image[i] != base[i]) require(allowed[i], "only config words and CRC change");
        }
    }

    private static int packedWord(int mode, int color) {
        int packedMode = (mode | ((4 - 1) << 3)) & 0xff;
        return (packedMode << 24) | color;
    }

    private static int read32(byte[] data, int offset) {
        return (data[offset] & 0xff)
                | ((data[offset + 1] & 0xff) << 8)
                | ((data[offset + 2] & 0xff) << 16)
                | ((data[offset + 3] & 0xff) << 24);
    }

    private static int crc32(byte[] data, int start, int end) {
        int crc = 0xffffffff;
        for (int i = start; i < end; i++) {
            crc ^= data[i] & 0xff;
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc & 1) != 0 ? 0xedb88320 ^ (crc >>> 1) : crc >>> 1;
            }
        }
        return ~crc;
    }

    private static byte[] sha256(byte[] data) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(data);
    }

    private static String hex(byte[] value) {
        StringBuilder result = new StringBuilder(value.length * 2);
        for (byte item : value) result.append(String.format(Locale.US, "%02x", item & 0xff));
        return result.toString();
    }

    private static void expectFailure(
            Class<? extends Throwable> expected,
            ThrowingAction action,
            String label
    ) throws Exception {
        assertions++;
        try {
            action.run();
        } catch (Throwable error) {
            if (expected.isInstance(error)) return;
            throw new AssertionError(label + ": unexpected " + error, error);
        }
        throw new AssertionError(label + ": did not fail");
    }

    private static void require(boolean condition, String label) {
        assertions++;
        if (!condition) throw new AssertionError(label);
    }

    @FunctionalInterface
    private interface ThrowingAction {
        void run() throws Exception;
    }
}
