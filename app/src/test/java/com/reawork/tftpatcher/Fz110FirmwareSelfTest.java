package com.reawork.tftpatcher;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Locale;

public final class Fz110FirmwareSelfTest {
    // Fz110 与 F90M 共用 DIS v2.5.11 固件，不新增资产文件。
    private static final int SHARED_DIS_SIZE = 103688;
    private static int assertions;

    public static void main(String[] args) throws Exception {
        VehicleModelCatalog.Match match = VehicleModelCatalog.find("N9DPK2530J1000");
        require(match != null, "N9DP serial matches catalog");
        require("N9DP".equals(match.code), "N9DP code preserved");
        require("Fz110".equals(match.displayName), "Fz110 display name");
        require("Fz110 (N9DP)".equals(VehicleModelCatalog.scanLabel("N9DPK2530J1000")), "scan label");
        require(VehicleModelCatalog.isKnownSerial("N9DPK2530J1000"), "14-char N9DP serial known");
        require(VehicleModelCatalog.find("n9dpk2530j1000") != null, "lowercase serial normalized");
        require(VehicleModelCatalog.isKnownSerial("N9DPK2530J10000"), "15-char N9DP serial known");
        require(!VehicleModelCatalog.isKnownSerial("N9DP"), "short serial rejected");
        require(VehicleModelCatalog.find("ZZZZK2530J1000") == null, "unknown code rejected");
        require(VehicleModelCatalog.find(null) == null, "null serial rejected");

        Path assets = assetsDir(args);
        byte[] stock = checkAsset(assets, "F90M_DIS_v2_5_11_stock.bin",
                "f81b55eac73154d1d172dd04fd499adad5d2af99d95bb5639476117db5721e17");
        byte[] speed = checkAsset(assets, "F90M_DIS_v2_5_11_speed.bin",
                "a55c25797249abb41282b1095c1d096d46562d8d8e8e663c3e4d99c56ea9a12c");
        require(!MessageDigest.isEqual(stock, speed), "speed image differs from stock");
        System.out.println("Fz110FirmwareSelfTest PASS (" + assertions + " assertions)");
    }

    private static byte[] checkAsset(Path assets, String name, String expectedSha256) throws Exception {
        Path file = assets.resolve(name);
        require(Files.isRegularFile(file), "asset exists: " + name);
        byte[] firmware = Files.readAllBytes(file);
        require(firmware.length == SHARED_DIS_SIZE, "asset size 103688: " + name);
        String sha256 = hex(MessageDigest.getInstance("SHA-256").digest(firmware));
        require(expectedSha256.equals(sha256), "asset sha256: " + name);
        return firmware;
    }

    private static Path assetsDir(String[] args) {
        if (args.length > 0) {
            return Path.of(args[0]);
        }
        Path root = Path.of(System.getProperty("user.dir"));
        Path candidate = root.resolve("app/src/main/assets");
        if (Files.isDirectory(candidate)) {
            return candidate;
        }
        candidate = root.resolve("src/main/assets");
        if (Files.isDirectory(candidate)) {
            return candidate;
        }
        throw new IllegalStateException("assets directory not found; run from repo root or app/, or pass its path as args[0]");
    }

    private static String hex(byte[] value) {
        StringBuilder b = new StringBuilder();
        for (byte x : value) b.append(String.format(Locale.US, "%02x", x & 255));
        return b.toString();
    }

    private static void require(boolean value, String label) {
        assertions++;
        if (!value) throw new AssertionError(label);
    }
}
