import com.google.devrel.gmscore.tools.apk.arsc.Chunk;
import com.google.devrel.gmscore.tools.apk.arsc.PackageChunk;
import com.google.devrel.gmscore.tools.apk.arsc.ResourceTableChunk;
import com.google.devrel.gmscore.tools.apk.arsc.ResourceValue;
import com.google.devrel.gmscore.tools.apk.arsc.StringPoolChunk;
import com.google.devrel.gmscore.tools.apk.arsc.TypeChunk;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;

/**
 * Ground-truth resources.arsc verifier built on Google's binary-resources parser
 * (the same code apkanalyzer uses). A hand-written resource table is only trustworthy
 * if an independent, Google-authored parser can walk it and resolve the file path.
 *
 * Usage: ResGroundTruth <resources.arsc> [expectId=0x7f010000] [expectPath=res/mipmap/ic_launcher.png]
 * Exit 0 only when the table parses and the expectations resolve.
 */
public final class ResGroundTruth {

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("usage: ResGroundTruth <resources.arsc> [expectId=0x..] [expectPath=..]");
            System.exit(2);
        }
        byte[] data = Files.readAllBytes(Paths.get(args[0]));
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        Chunk root = Chunk.newInstance(buf);
        if (!(root instanceof ResourceTableChunk)) {
            System.err.println("not a ResourceTableChunk: " + root.getClass());
            System.exit(1);
        }
        ResourceTableChunk table = (ResourceTableChunk) root;
        StringPoolChunk values = table.getStringPool();
        System.out.println("value strings: " + values.getStringCount()
                + " (utf8=" + values.isUTF8() + ")");
        for (int i = 0; i < values.getStringCount(); i++) {
            System.out.println("  value[" + i + "] = " + values.getString(i));
        }

        String wantId = null;
        String wantPath = null;
        for (int i = 1; i < args.length; i++) {
            String a = args[i];
            if (a.startsWith("expectId=")) wantId = a.substring("expectId=".length());
            else if (a.startsWith("expectPath=")) wantPath = a.substring("expectPath=".length());
        }

        String resolvedPath = null;
        int resolvedId = 0;
        int problems = 0;

        for (PackageChunk pkg : table.getPackages()) {
            System.out.println("package id=0x" + Integer.toHexString(pkg.getId())
                    + " typeStrings=" + pkg.getTypeStringPool().getStringCount()
                    + " keyStrings=" + pkg.getKeyStringPool().getStringCount());
            for (TypeChunk type : pkg.getTypeChunks()) {
                System.out.println("  type id=" + type.getId() + " name=" + type.getTypeName()
                        + " config=" + type.getConfiguration()
                        + " entries=" + type.getTotalEntryCount());
                for (Map.Entry<Integer, TypeChunk.Entry> e : type.getEntries().entrySet()) {
                    TypeChunk.Entry entry = e.getValue();
                    String key = pkg.getKeyStringPool().getString(entry.keyIndex());
                    ResourceValue v = entry.value();
                    int id = (pkg.getId() << 24) | (type.getId() << 16) | e.getKey();
                    String desc;
                    if (v != null && v.type() == ResourceValue.Type.STRING) {
                        String path = values.getString(v.data());
                        desc = "STRING -> " + path;
                        resolvedPath = path;
                        resolvedId = id;
                    } else {
                        desc = (v == null ? "null" : (v.type() + " data=" + v.data()));
                    }
                    System.out.printf("    entry 0x%08x key=%s %s%n", id, key, desc);
                    if (v == null || v.type() != ResourceValue.Type.STRING) problems++;
                }
            }
        }

        int failures = 0;
        if (resolvedId == 0) {
            System.out.println("EXPECT-FAIL: no string-valued entry found");
            failures++;
        }
        if (wantId != null) {
            long expected = Long.parseLong(wantId.replace("0x", ""), 16);
            if ((resolvedId >>> 0) == (int) expected) {
                System.out.println("expect ok: resource id " + wantId);
            } else {
                System.out.println("EXPECT-FAIL: resource id 0x" + Integer.toHexString(resolvedId)
                        + " != " + wantId);
                failures++;
            }
        }
        if (wantPath != null) {
            if (wantPath.equals(resolvedPath)) {
                System.out.println("expect ok: file path " + wantPath);
            } else {
                System.out.println("EXPECT-FAIL: path " + resolvedPath + " != " + wantPath);
                failures++;
            }
        }
        System.out.println(failures == 0 && problems == 0
                ? "resources: PASS"
                : "resources: FAIL (" + (failures + problems) + " problem(s))");
        System.exit(failures == 0 && problems == 0 ? 0 : 1);
    }
}
