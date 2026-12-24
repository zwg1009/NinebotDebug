package com.reawork.tftpatcher;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;

/**
 * F2Z 110 Max DIS 2401 灯效固件包生成器。
 *
 * 底包固定为版本六明文镜像（assets/F2Z_110MAX_DIS_2401_lighting_base.bin），
 * 只改写两路灯效配置字与容器 CRC，再按原厂 TEA 容器加密。
 */
final class F2ZFirmwareGenerator {
    static final int BASE_SIZE = 430156;
    static final String BASE_SHA256 =
            "eee3fe2abb4b8f6d9bfd48ee614c2651f0749c97040eb074fe95f327917fedaa";
    static final String DEFAULT_ENCRYPTED_SHA256 =
            "7dd254148e523a4a1795a79ba817fe2a7533627b0e0bbdc8fe37dc55e078198f";
    static final String BASE_ASSET = "F2Z_110MAX_DIS_2401_lighting_base.bin";

    private static final int CONFIG_MAGIC_OFFSET = 0x67be0;
    private static final int DECLARED_IMAGE_SIZE = 0x68c48;
    private static final int CONTAINER_HEADER_SIZE = 0x400;
    private static final int CONTAINER_CRC_OFFSET = 0x10;
    private static final int CONFIG_MAGIC = 0x4c475636;
    private static final int[] OFFSETS = {
            0x67be4, // fixed_enabled
            0x67be8, // threshold_w
            0x67bec, // min_speed_raw
            0x67bf0, // enter_delay_ms
            0x67bf4, // exit_delay_ms
            0x67bf8, // peak_enabled
            0x67bfc, // peak_threshold
            0x67c00, // power_packed
            0x67c04, // power_color2
            0x67c08, // power_shift
            0x67c0c, // parking_packed
            0x67c10, // parking_color2
            0x67c14, // parking_shift
            0x67c18, // running_packed
            0x67c1c, // running_color2
            0x67c20, // running_shift
            0x67c24, // display_enabled
            0x67c28, // nitro_source
            0x67c2c, // trigger_mode
            0x67c30  // throttle_percent
    };
    private static final byte[] MAGIC = "RAW D3X2FCT\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] CODE_SIGNATURE = hex("2de9ff5083b00020");

    private static final int POWER_COLOR1 = 0xFF69B4;
    private static final int POWER_COLOR2 = 0x00D7FF;
    private static final int PARKING_COLOR2 = 0x00D7FF;
    private static final int RUNNING_COLOR2 = 0xFF4FD8;
    private static final int FREQUENCY_HZ = 4;

    private static final int[] CRC_TABLE = new int[256];

    static {
        for (int n = 0; n < 256; n++) {
            int c = n;
            for (int k = 0; k < 8; k++) {
                c = (c & 1) != 0 ? (0xEDB88320 ^ (c >>> 1)) : (c >>> 1);
            }
            CRC_TABLE[n] = c;
        }
    }

    private F2ZFirmwareGenerator() {
    }

    static final class Config {
        int parkingMode = 2;          // 0 常亮 / 2 呼吸
        int parkingShift = 3;         // 1..5 -> 约 0.5 / 1 / 2 / 4 / 8 秒
        int parkingColor = 0xFF69B4;  // 0xRRGGBB
        boolean runningEnabled = true;
        int runningMode = 2;
        int runningShift = 3;
        int runningColor = 0x87CEFA;
        boolean displayEnabled = true;
    }

    static final class Result {
        final byte[] bytes;
        final String sha256;
        final String fileName;
        final String summary;

        Result(byte[] bytes, String sha256, String fileName, String summary) {
            this.bytes = bytes;
            this.sha256 = sha256;
            this.fileName = fileName;
            this.summary = summary;
        }
    }

    static Result generate(byte[] base, Config config) throws Exception {
        if (base == null || base.length != BASE_SIZE) {
            throw new SecurityException("内置底包大小不正确");
        }
        if (!BASE_SHA256.equalsIgnoreCase(sha256Hex(base))) {
            throw new SecurityException("内置底包校验失败，已停止生成");
        }
        if (config == null) {
            throw new IllegalArgumentException("缺少灯效参数");
        }
        int[] derived = deriveConfig(config);
        byte[] plain = base.clone();

        if (!Arrays.equals(Arrays.copyOfRange(plain, 0, MAGIC.length), MAGIC)) {
            throw new SecurityException("底包车型容器不匹配");
        }
        if (!Arrays.equals(Arrays.copyOfRange(plain, 0x67594, 0x6759c), CODE_SIGNATURE)) {
            throw new SecurityException("版本六附加代码入口特征不匹配");
        }
        if (read32(plain, CONFIG_MAGIC_OFFSET) != CONFIG_MAGIC) {
            throw new SecurityException("版本六参数区标识不匹配");
        }
        int declaredSize = read32(plain, 0x0c);
        if (declaredSize != DECLARED_IMAGE_SIZE
                || CONTAINER_HEADER_SIZE + declaredSize + 4 != plain.length) {
            throw new SecurityException("底包镜像长度不匹配");
        }

        for (int i = 0; i < OFFSETS.length; i++) {
            write32(plain, OFFSETS[i], derived[i]);
        }
        write32(plain, CONTAINER_CRC_OFFSET,
                crc32(plain, CONTAINER_HEADER_SIZE, CONTAINER_HEADER_SIZE + declaredSize));

        boolean[] allowed = new boolean[plain.length];
        for (int i = 0; i < 4; i++) {
            allowed[CONTAINER_CRC_OFFSET + i] = true;
        }
        for (int offset : OFFSETS) {
            for (int i = 0; i < 4; i++) {
                allowed[offset + i] = true;
            }
        }
        for (int i = 0; i < plain.length; i++) {
            if (plain[i] != base[i] && !allowed[i]) {
                throw new SecurityException("检测到预期之外的固件修改：0x" + Integer.toHexString(i));
            }
        }

        byte[] encrypted = new NinebotTea().encrypt(plain);
        if (encrypted.length != 430160) {
            throw new IllegalStateException("固件包大小异常：" + encrypted.length);
        }
        String sha256 = sha256Hex(encrypted);
        String summary = summary(config);
        String name = fileName(config);
        return new Result(encrypted, sha256, name, summary);
    }

    static String fileName(Config config) {
        String running = config.runningEnabled ? modeName(config.runningMode) : "已关闭";
        return "F2Z110MAX_DIS2401_P档" + modeName(config.parkingMode)
                + "_行车" + running + "_单色_版本六.bin";
    }

    static String summary(Config config) {
        return "P 档 " + modeName(config.parkingMode)
                + " · 行车 " + (config.runningEnabled ? modeName(config.runningMode) : "已关闭");
    }

    static String modeName(int mode) {
        if (mode == 0) return "常亮";
        if (mode == 2) return "呼吸";
        return "未知";
    }

    static String sha256Hex(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder out = new StringBuilder(digest.length * 2);
        for (byte value : digest) {
            out.append(String.format(Locale.US, "%02x", value & 0xFF));
        }
        return out.toString();
    }

    private static int[] deriveConfig(Config config) {
        validate(config, config.parkingMode, config.parkingShift, config.parkingColor, "P 档");
        validate(config, config.runningMode, config.runningShift, config.runningColor, "行车灯");
        int[] values = new int[OFFSETS.length];
        values[0] = 1;                 // fixed_enabled
        values[1] = 10000;             // threshold_w (10 kW)
        values[2] = 3000;              // min_speed_raw (3 km/h)
        values[3] = 100;               // enter_delay_ms
        values[4] = 250;               // exit_delay_ms
        values[5] = 0;                 // peak_enabled
        values[6] = 50;                // peak_threshold
        values[7] = packedWord(1, FREQUENCY_HZ, POWER_COLOR1);
        values[8] = POWER_COLOR2;
        values[9] = 3;                 // power_shift
        values[10] = packedWord(config.parkingMode, FREQUENCY_HZ, config.parkingColor);
        values[11] = PARKING_COLOR2;
        values[12] = config.parkingShift;
        values[13] = config.runningEnabled
                ? packedWord(config.runningMode, FREQUENCY_HZ, config.runningColor) : 0;
        values[14] = config.runningEnabled ? RUNNING_COLOR2 : 0;
        values[15] = config.runningEnabled ? config.runningShift : 0;
        values[16] = config.displayEnabled ? 1 : 0;
        values[17] = 1;                // nitro_source
        values[18] = 0;                // trigger_mode
        values[19] = 60;               // throttle_percent
        return values;
    }

    private static void validate(Config config, int mode, int shift, int color, String label) {
        if (mode != 0 && mode != 2) {
            throw new IllegalArgumentException(label + "灯效仅支持常亮或呼吸");
        }
        if (shift < 1 || shift > 5) {
            throw new IllegalArgumentException(label + "呼吸周期无效");
        }
        if (color < 0 || color > 0xFFFFFF) {
            throw new IllegalArgumentException(label + "颜色格式无效");
        }
    }

    private static int packedWord(int mode, int hz, int color) {
        int packedMode = (mode | ((hz - 1) << 3)) & 0xFF;
        return ((packedMode << 24) | (color & 0xFFFFFF));
    }

    private static int crc32(byte[] data, int start, int end) {
        int crc = 0xFFFFFFFF;
        for (int i = start; i < end; i++) {
            crc = CRC_TABLE[(crc ^ (data[i] & 0xFF)) & 0xFF] ^ (crc >>> 8);
        }
        return ~crc;
    }

    private static int read32(byte[] data, int offset) {
        return (data[offset] & 0xFF)
                | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16)
                | ((data[offset + 3] & 0xFF) << 24);
    }

    private static void write32(byte[] data, int offset, int value) {
        data[offset] = (byte) (value & 0xFF);
        data[offset + 1] = (byte) ((value >>> 8) & 0xFF);
        data[offset + 2] = (byte) ((value >>> 16) & 0xFF);
        data[offset + 3] = (byte) ((value >>> 24) & 0xFF);
    }

    private static byte[] hex(String value) {
        byte[] out = new byte[value.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
