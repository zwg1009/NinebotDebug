package com.reawork.tftpatcher;

import java.util.Arrays;

public final class LightingProtocolSelfTest {
    private static int assertions;

    public static void main(String[] args) throws Exception {
        equal("5AA5003E0170F1", LightingProtocol.readRequest());
        equal("5AA5103E0170F100000000000000000000000000000000", LightingProtocol.resetRequest());
        equal("5AA5103E0170F1041AFF69B400D7FF1887CEFAFF4FD8A5",
                LightingProtocol.setRequest(LightingProtocol.defaults()));
        byte[] ack = hex("5AA510013E71F1041AFF69B400D7FF1887CEFAFF4FD8A5");

        require(LightingProtocol.isReply(ack), "accept v3 reply");
        LightingProtocol.Settings defaults = LightingProtocol.readSettings(ack);
        require(defaults.sameSetting(LightingProtocol.defaults()), "read both defaults");
        require(defaults.parking.rgb() == 0xFFFF69B4, "parking default RGB");
        require(defaults.parking.secondRgb() == 0xFF00D7FF, "parking alternate default RGB");
        require(defaults.running.rgb() == 0xFF87CEFA, "running default RGB");
        require(defaults.running.secondRgb() == 0xFFFF4FD8, "running second default RGB");
        require(LightingProtocol.alternatingSecondColor(LightingProtocol.PARKING) == 0xFF00D7FF,
                "parking mode selection alternate RGB");
        require(LightingProtocol.alternatingSecondColor(LightingProtocol.RUNNING) == 0xFFFF4FD8,
                "running mode selection alternate RGB");
        NinebotEncryption2 encryption = new NinebotEncryption2("NINEBOT_TEST");
        encryption.establish(hex("00112233445566778899AABBCCDDEEFF"),
                hex("FFEEDDCCBBAA99887766554433221100"));
        byte[] writePlain = LightingProtocol.setRequest(defaults);
        byte[] writeWire = encryption.encryptFrame(2, writePlain);
        require(writeWire.length == 29, "v3 encrypted write length");
        NinebotEncryption2.DecryptedFrame decodedWrite = encryption.decryptFrame(writeWire);
        require(decodedWrite.valid && Arrays.equals(decodedWrite.plain, writePlain),
                "v3 settings pass real Encryption2 codec");
        NinebotEncryption2.DecryptedFrame decodedAck = encryption.decryptFrame(
                encryption.encryptFrame(3, ack));
        require(decodedAck.valid && LightingProtocol.readSettings(decodedAck.plain).sameSetting(defaults),
                "v3 ACK passes real Encryption2 codec and parser");
        writeWire[10] ^= 0x01;
        require(!encryption.decryptFrame(writeWire).valid, "tampered wire fails MAC");

        require(LightingProtocol.modeName(LightingProtocol.RAINBOW).equals("彩虹"), "rainbow label");
        for (int pMode = 0; pMode <= LightingProtocol.RAINBOW; pMode++) {
            for (int dMode = 0; dMode <= LightingProtocol.RAINBOW; dMode++) {
                LightingProtocol.Settings settings = new LightingProtocol.Settings(
                        new LightingProtocol.State(LightingProtocol.PARKING, pMode, 0, 127, 255, 25, 50, 75),
                        new LightingProtocol.State(LightingProtocol.RUNNING, dMode, 255, 0, 128, 200, 150, 100));
                byte[] request = LightingProtocol.setRequest(settings);
                require(request.length == 23 && request[2] == 16, "complete atomic payload");
                require(request[7] == 4 && (request[8] & 7) == pMode && (request[15] & 7) == dMode,
                        "mode positions " + pMode + "/" + dMode);
                require(LightingProtocol.unpackStrobeHz(request[8] & 255) == 4
                        && LightingProtocol.unpackStrobeHz(request[15] & 255) == 4,
                        "default strobe frequency encoded");
                require((request[9] & 255) == 0 && (request[10] & 255) == 127
                        && (request[11] & 255) == 255, "parking RGB byte order");
                require((request[16] & 255) == 255 && (request[17] & 255) == 0
                        && (request[18] & 255) == 128, "running RGB byte order");
                byte[] reply = request.clone();
                reply[3] = 1;
                reply[4] = 0x3E;
                reply[5] = 0x71;
                require(LightingProtocol.readSettings(reply).sameSetting(settings),
                        "all mode combinations round trip");
                if (pMode == LightingProtocol.RAINBOW || dMode == LightingProtocol.RAINBOW) {
                    NinebotEncryption2.DecryptedFrame encryptedReply = encryption.decryptFrame(
                            encryption.encryptFrame(4, reply));
                    require(encryptedReply.valid
                            && LightingProtocol.readSettings(encryptedReply.plain).sameSetting(settings),
                            "rainbow survives real encrypted reply");
                }
            }
        }

        LightingProtocol.State runningAlternating = new LightingProtocol.State(
                LightingProtocol.RUNNING, LightingProtocol.ALTERNATING,
                0x12, 0x34, 0x56, 0xA1, 0xB2, 0xC3);
        LightingProtocol.Settings alternatingSettings = defaults.with(runningAlternating);
        byte[] alternatingRequest = LightingProtocol.setRequest(alternatingSettings);
        require((alternatingRequest[15] & 255) == LightingProtocol.packMode(
                LightingProtocol.ALTERNATING, LightingProtocol.DEFAULT_STROBE_HZ),
                "running alternating mode is encoded at F1 running-mode offset");
        require((alternatingRequest[16] & 255) == 0x12
                        && (alternatingRequest[17] & 255) == 0x34
                        && (alternatingRequest[18] & 255) == 0x56,
                "running alternating left RGB is encoded in F1 channel order");
        require((alternatingRequest[19] & 255) == 0xA1
                        && (alternatingRequest[20] & 255) == 0xB2
                        && (alternatingRequest[21] & 255) == 0xC3,
                "running alternating right RGB is encoded separately in F1 channel order");
        byte[] alternatingAck = alternatingRequest.clone();
        alternatingAck[3] = LightingProtocol.BOARD_ID;
        alternatingAck[4] = LightingProtocol.BT_ID;
        alternatingAck[5] = LightingProtocol.ACK_COMMAND;
        LightingProtocol.State alternatingReadback = LightingProtocol.readSettings(alternatingAck).running;
        require(alternatingReadback.sameSetting(runningAlternating),
                "running alternating mode and both RGB values survive firmware readback");

        for (int hz = 1; hz <= 10; hz++) {
            LightingProtocol.State state = new LightingProtocol.State(LightingProtocol.RUNNING,
                    LightingProtocol.STROBE, 1, 2, 3, 4, 5, 6, hz);
            LightingProtocol.Settings setting = defaults.with(state);
            byte[] request = LightingProtocol.setRequest(setting);
            require(LightingProtocol.unpackStrobeHz(request[15] & 255) == hz,
                    "F1 packs frequency " + hz + " Hz");
            byte[] reply = request.clone();
            reply[3] = 1;
            reply[4] = 0x3E;
            reply[5] = 0x71;
            require(LightingProtocol.readSettings(reply).running.strobeHz == hz,
                    "F1 frequency round trips " + hz + " Hz");
        }

        LightingProtocol.State customP = new LightingProtocol.State(0, 1, 25, 50, 75);
        LightingProtocol.State customD = new LightingProtocol.State(1, 2, 100, 150, 200);
        LightingProtocol.Settings both = defaults.with(customP).with(customD);
        require(both.parking.sameSetting(customP), "replace parking only");
        require(both.running.sameSetting(customD), "replace running only");
        LightingProtocol.Settings resetP = both.with(LightingProtocol.defaultState(0));
        require(resetP.running.sameSetting(customD), "parking reset preserves running");
        require(resetP.parking.sameSetting(defaults.parking), "parking reset default");
        LightingProtocol.Settings resetD = both.with(LightingProtocol.defaultState(1));
        require(resetD.parking.sameSetting(customP), "running reset preserves parking");
        require(resetD.running.sameSetting(defaults.running), "running reset default");
        require(!both.sameSetting(resetP), "full ACK detects parking mismatch");
        require(!both.sameSetting(resetD), "full ACK detects running mismatch");
        require(!customP.sameSetting(new LightingProtocol.State(0, 2, 25, 50, 75)),
                "ACK compares mode");
        require(!customP.sameSetting(new LightingProtocol.State(1, 1, 25, 50, 75)),
                "ACK compares zone");

        require(!LightingProtocol.isReply(null), "reject null");
        require(!LightingProtocol.isReply(Arrays.copyOf(ack, 16)), "reject short");
        require(!LightingProtocol.isReply(Arrays.copyOf(ack, 18)), "reject trailing data");
        require(!LightingProtocol.isReply(hex("5AA504013E71F0FF69B4A5")), "reject legacy v1 ACK");
        int[] headerPositions = {0, 1, 2, 3, 4, 5, 6, 7, 22};
        for (int index : headerPositions) {
            byte[] malformed = ack.clone();
            malformed[index] ^= 0x01;
            rejectReply(malformed, "reject invalid header/version/marker at " + index);
        }
        for (int index : new int[]{8, 15}) {
            for (int mode : new int[]{5, 255}) {
                byte[] malformed = ack.clone();
                malformed[index] = (byte) mode;
                rejectReply(malformed, "reject invalid mode " + index + "/" + mode);
            }
        }
        invalid(() -> new LightingProtocol.State(-1, 0, 0, 0, 0), "negative zone");
        invalid(() -> new LightingProtocol.State(2, 0, 0, 0, 0), "unknown zone");
        invalid(() -> new LightingProtocol.State(0, -1, 0, 0, 0), "negative mode");
        invalid(() -> new LightingProtocol.State(1, 5, 0, 0, 0), "unknown mode");
        invalid(() -> new LightingProtocol.State(0, 0, -1, 0, 0), "red below range");
        invalid(() -> new LightingProtocol.State(0, 0, 0, 256, 0), "green above range");
        invalid(() -> new LightingProtocol.State(1, 0, 0, 0, 256), "blue above range");
        invalid(() -> new LightingProtocol.State(0, 0, 0, 0, 0, 0, 0, 0, 0), "frequency below range");
        invalid(() -> new LightingProtocol.State(0, 0, 0, 0, 0, 0, 0, 0, 11), "frequency above range");
        invalid(() -> new LightingProtocol.Settings(defaults.running, defaults.parking), "swapped zones");
        invalid(() -> new LightingProtocol.Settings(null, defaults.running), "null parking");
        invalid(() -> both.with(null), "null replacement");
        invalid(() -> both.state(2), "unknown state zone");
        invalid(() -> LightingProtocol.setRequest(null), "null write settings");
        System.out.println("LightingProtocolSelfTest PASS (" + assertions + " assertions)");
    }

    private static void rejectReply(byte[] frame, String name) {
        require(!LightingProtocol.isReply(frame), name);
        invalid(() -> LightingProtocol.readSettings(frame), name + " parse");
    }

    private static void invalid(Runnable action, String name) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            assertions++;
            return;
        }
        throw new AssertionError("Expected rejection: " + name);
    }

    private static void equal(String expected, byte[] actual) {
        StringBuilder text = new StringBuilder();
        for (byte value : actual) {
            text.append(String.format("%02X", value & 255));
        }
        require(expected.contentEquals(text), "wire bytes: " + text);
    }

    private static byte[] hex(String value) {
        byte[] result = new byte[value.length() / 2];
        for (int i = 0; i < result.length; i++) {
            result[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        }
        return result;
    }

    private static void require(boolean value, String message) {
        if (!value) {
            throw new AssertionError(message);
        }
        assertions++;
    }
}
