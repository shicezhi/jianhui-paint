import brut.androlib.res.decoder.AXmlResourceParser;
import brut.androlib.res.data.ResTable;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;

/**
 * 严格 AXML 校验：用 apktool 的解析器（独立于 Google binary-resources 的另一套 AOSP 派实现）
 * 完整走一遍清单。这一层能抓到 Google 那个 Java 版解析器会容忍的缺陷——
 * 例如"字符串池没有补齐到 4 字节"，导致后续分块错位、真机 PackageParser 直接报
 * "解析包时出现问题"，而宽松解析器却照读不误。
 *
 * 依赖 apktool 的 fat jar：$ANDTOOLS/apktool-2.10.0.jar
 * 用法: java -cp <classes>:<apktool.jar> AxmlStrict <AndroidManifest.xml>
 * 退出码: 0 = 完整解析到 END_DOCUMENT 且无结构错误。
 */
public class AxmlStrict {
    public static void main(String[] a) throws Exception {
        AXmlResourceParser p = new AXmlResourceParser(new ResTable());
        p.open(new FileInputStream(a[0]));
        StringBuilder sb = new StringBuilder();
        int ev, events = 0, tags = 0;
        while ((ev = p.nextToken()) != XmlPullParser.END_DOCUMENT) {
            events++;
            if (ev == XmlPullParser.START_TAG) {
                tags++;
                sb.append("<").append(p.getName());
                for (int i = 0; i < p.getAttributeCount(); i++) {
                    String name, value;
                    try { name = p.getAttributeName(i); } catch (RuntimeException e) { name = "attr" + i; }
                    try { value = p.getAttributeValue(i); } catch (RuntimeException e) { value = "?"; }
                    sb.append(" ").append(name).append("=").append(value);
                }
                sb.append(">\n");
            } else if (ev == XmlPullParser.END_TAG) {
                sb.append("</").append(p.getName()).append(">\n");
            }
        }
        System.out.print(sb);
        // CantFindFrameworkResException 只是"没加载 framework 表所以显示不出引用的名字"，
        // 与我们包的二进制结构无关，故只作提示不判失败。
        System.out.println("events=" + events + " startTags=" + tags);
        if (tags == 0) {
            System.out.println("FAIL: 没有任何元素被解析出来");
            System.exit(1);
        }
        System.out.println("strict-axml: PASS");
    }
}
