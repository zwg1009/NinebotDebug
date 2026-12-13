package com.reawork.tftpatcher;

import java.util.Arrays;
import java.util.List;

public final class DisplayCapProtocolSelfTest {
    private static int assertions;

    public static void main(String[] args) throws Exception {
        equal("5AA5003E0170F7", DisplayCapProtocol.readRequest());
        equal("5AA5033E0170F70200A5", DisplayCapProtocol.setRequest(false));
        equal("5AA5033E0170F70201A5", DisplayCapProtocol.setRequest(true));
        reject(null, "null reply");
        reject(hex("5AA503013E71F7010019"), "legacy opposite-semantics reply off");
        reject(hex("5AA503013E71F7010119"), "legacy opposite-semantics reply on");

        NinebotEncryption2 encryption = new NinebotEncryption2("NINEBOT_TEST");
        encryption.establish(hex("00112233445566778899AABBCCDDEEFF"),
                hex("FFEEDDCCBBAA99887766554433221100"));
        for (boolean enabled : new boolean[]{false, true}) {
            byte[] ack = hex(enabled ? "5AA503013E71F7020119" : "5AA503013E71F7020019");
            require(DisplayCapProtocol.isReply(ack), "accept actual state " + enabled);
            require(DisplayCapProtocol.readEnabled(ack) == enabled, "parse actual state " + enabled);
            require(!DisplayCapProtocol.isReply(DisplayCapProtocol.setRequest(enabled)), "reject request direction");
            for (int length = 0; length < 24; length++) {
                if (length != ack.length) reject(Arrays.copyOf(ack, length), "wrong length " + length);
            }
            for (int index : new int[]{0, 1, 2, 3, 4, 5, 6, 7, 9}) {
                for (int value = 0; value <= 255; value++) {
                    if (value == (ack[index] & 255)) continue;
                    byte[] malformed = ack.clone();
                    malformed[index] = (byte) value;
                    reject(malformed, "invalid field " + index + "/" + value);
                }
            }
            for (int value = 2; value <= 255; value++) {
                byte[] malformed = ack.clone();
                malformed[8] = (byte) value;
                reject(malformed, "non-boolean state " + value);
            }

            byte[] request = DisplayCapProtocol.setRequest(enabled);
            NinebotEncryption2.DecryptedFrame decodedRequest = encryption.decryptFrame(
                    encryption.encryptFrame(2, request));
            require(decodedRequest.valid && Arrays.equals(request, decodedRequest.plain),
                    "write survives actual Encryption2 codec");
            byte[] wire = encryption.encryptFrame(3, ack);
            require(wire.length == 16, "encrypted F7 reply length");
            for (int split = 0; split <= wire.length; split++) {
                EncryptedNotificationBuffer buffer = new EncryptedNotificationBuffer();
                List<byte[]> frames = buffer.append(Arrays.copyOfRange(wire, 0, split));
                frames.addAll(buffer.append(Arrays.copyOfRange(wire, split, wire.length)));
                require(frames.size() == 1, "one frame at split " + split);
                NinebotEncryption2.DecryptedFrame decoded = encryption.decryptFrame(frames.get(0));
                require(decoded.valid && DisplayCapProtocol.readEnabled(decoded.plain) == enabled,
                        "fragmented state " + enabled + " at split " + split);
            }
            EncryptedNotificationBuffer bytes = new EncryptedNotificationBuffer();
            int received = 0;
            for (byte value : wire) received += bytes.append(new byte[]{value}).size();
            require(received == 1, "one-byte notifications reassemble");
            byte[] doubled = new byte[wire.length * 2];
            System.arraycopy(wire, 0, doubled, 0, wire.length);
            System.arraycopy(wire, 0, doubled, wire.length, wire.length);
            require(new EncryptedNotificationBuffer().append(doubled).size() == 2,
                    "coalesced notifications reassemble");
            wire[8] ^= 1;
            require(!encryption.decryptFrame(wire).valid, "tampered ACK fails MAC");
        }
        System.out.println("DisplayCapProtocolSelfTest PASS (" + assertions + " assertions)");
    }

    private static void reject(byte[] frame, String message) {
        require(!DisplayCapProtocol.isReply(frame), message);
        try {
            DisplayCapProtocol.readEnabled(frame);
        } catch (IllegalArgumentException expected) {
            assertions++;
            return;
        }
        throw new AssertionError("Parser accepted " + message);
    }

    private static void equal(String expected, byte[] actual) {
        require(Arrays.equals(hex(expected), actual), "request " + expected);
    }

    private static byte[] hex(String text) {
        byte[] value = new byte[text.length() / 2];
        for (int i = 0; i < value.length; i++) {
            value[i] = (byte) Integer.parseInt(text.substring(i * 2, i * 2 + 2), 16);
        }
        return value;
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        assertions++;
    }
}
