import com.google.devrel.gmscore.tools.apk.arsc.Chunk;
import com.google.devrel.gmscore.tools.apk.arsc.ChunkWithChunks;
import com.google.devrel.gmscore.tools.apk.arsc.ResourceValue;
import com.google.devrel.gmscore.tools.apk.arsc.XmlAttribute;
import com.google.devrel.gmscore.tools.apk.arsc.XmlEndElementChunk;
import com.google.devrel.gmscore.tools.apk.arsc.XmlNodeChunk;
import com.google.devrel.gmscore.tools.apk.arsc.XmlStartElementChunk;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;

/**
 * Ground-truth AXML decoder built on Google's binary-resources parser
 * (com.google.devrel.gmscore.tools.apk.arsc - the same code apkanalyzer uses).
 * Prints the element tree with typed attribute values, so we can assert that a
 * hand-built AndroidManifest.xml is really readable by the Android toolchain.
 *
 * Usage: AxmlGroundTruth <AndroidManifest.xml> [expect:key=value ...]
 * Exit code 0 only when the manifest decodes and every expectation matches.
 */
public final class AxmlGroundTruth {

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("usage: AxmlGroundTruth <AndroidManifest.xml> [expect:...]");
            System.exit(2);
        }
        byte[] data = Files.readAllBytes(Paths.get(args[0]));
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        Chunk root = Chunk.newInstance(buf);
        if (!(root instanceof ChunkWithChunks)) {
            System.err.println("NOT a ChunkWithChunks: " + root.getClass());
            System.exit(1);
        }
        StringBuilder flat = new StringBuilder();
        int elements = 0, attrs = 0, depth = 0;
        for (Map.Entry<Integer, Chunk> e : ((ChunkWithChunks) root).getChunks().entrySet()) {
            Chunk c = e.getValue();
            if (c instanceof XmlStartElementChunk) {
                XmlStartElementChunk se = (XmlStartElementChunk) c;
                elements++;
                StringBuilder line = new StringBuilder(repeat(depth)).append('<').append(se.getName());
                for (XmlAttribute a : se.getAttributes()) {
                    attrs++;
                    ResourceValue v = a.typedValue();
                    String shown;
                    if (v.type() == ResourceValue.Type.STRING) {
                        shown = "\"" + a.rawValue() + "\"";
                    } else if (v.type() == ResourceValue.Type.INT_BOOLEAN) {
                        shown = v.data() != 0 ? "true" : "false";
                    } else if (v.type() == ResourceValue.Type.INT_DEC) {
                        shown = Integer.toString(v.data());
                    } else {
                        shown = "0x" + Integer.toHexString(v.data()) + "/" + v.type();
                    }
                    line.append(' ').append(a.name()).append('=').append(shown);
                    String bare = shown.replace("\"", "");
                    flat.append(se.getName()).append('/').append(a.name()).append('=').append(bare).append('\n');
                }
                System.out.println(line.append('>'));
                flat.append("element:").append(se.getName()).append('\n');
                depth++;
            } else if (c instanceof XmlEndElementChunk) {
                depth = Math.max(0, depth - 1);
                System.out.println(repeat(depth) + "</" + ((XmlEndElementChunk) c).getName() + ">");
            } else if (c instanceof XmlNodeChunk) {
                // namespace chunk, not interesting here
            }
        }
        System.out.println("---");
        System.out.println("elements=" + elements + " attributes=" + attrs);

        int failures = 0;
        for (int i = 1; i < args.length; i++) {
            String arg = args[i];
            if (!arg.startsWith("expect:")) continue;
            String kv = arg.substring("expect:".length());
            boolean wantAbsent = kv.startsWith("!");
            if (wantAbsent) kv = kv.substring(1);
            int eq = kv.indexOf('=');
            String key = eq < 0 ? kv : kv.substring(0, eq);
            String value = eq < 0 ? null : kv.substring(eq + 1);
            String needle = value == null ? null : key + "=" + value + "\n";
            boolean present = value == null
                    ? flat.indexOf(key) >= 0
                    : flat.indexOf(needle) >= 0 || flat.indexOf(key + "=" + value) >= 0;
            if (wantAbsent) {
                if (present) { System.out.println("EXPECT-FAIL: found " + key + " but it must be absent"); failures++; }
                else System.out.println("expect ok: " + key + " absent");
            } else {
                if (present) System.out.println("expect ok: " + (value == null ? key : key + "=" + value));
                else { System.out.println("EXPECT-FAIL: missing " + (value == null ? key : key + "=" + value)); failures++; }
            }
        }
        System.out.println(failures == 0 ? "ground-truth: PASS" : "ground-truth: " + failures + " expectation(s) failed");
        System.exit(failures == 0 && elements > 0 ? 0 : 1);
    }

    private static String repeat(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append("  ");
        return sb.toString();
    }
}
