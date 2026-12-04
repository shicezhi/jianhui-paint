import com.jianhui.paint.ProjectCodec;
public class CodecTest {
    public static void main(String[] a) throws Exception {
        ProjectCodec.ProjectRecord r = new ProjectCodec.ProjectRecord();
        r.id = "p1764843000000-1234";
        r.name = "测试作品 \"带引号\" \n换行";
        r.created = 1764843000000L;
        r.updated = 1764843999999L;
        r.width = 1080; r.height = 1440;
        r.layers.add(new ProjectCodec.LayerRecord("图层 1", 100, true, "layer0.png"));
        r.layers.add(new ProjectCodec.LayerRecord("图层 2", 55, false, "layer1.png"));
        String json = ProjectCodec.encode(r);
        System.out.println("JSON: " + json);
        ProjectCodec.ProjectRecord back = ProjectCodec.decode(json);
        boolean ok = r.id.equals(back.id)
            && r.name.equals(back.name)
            && back.created == r.created && back.updated == r.updated
            && back.width == 1080 && back.height == 1440
            && back.layers.size() == 2
            && "图层 2".equals(back.layers.get(1).name)
            && back.layers.get(1).opacity == 55
            && !back.layers.get(1).visible
            && "layer1.png".equals(back.layers.get(1).file);
        System.out.println("round trip: " + (ok ? "PASS" : "FAIL"));
        // mutated / minimal json must not explode
        ProjectCodec.ProjectRecord minimal = ProjectCodec.decode("{\"id\":\"x\"}");
        System.out.println("minimal decode layers=" + minimal.layers.size()
            + " w=" + minimal.width + " name=" + minimal.name);
        ProjectCodec.ProjectRecord weird = ProjectCodec.decode(
            "{\"id\":\"y\",\"width\":-5,\"height\":0,\"layers\":[null,3,{\"opacity\":999}]}");
        System.out.println("weird decode w=" + weird.width + " h=" + weird.height
            + " layers=" + weird.layers.size() + " opacity=" + weird.layers.get(0).opacity);
        System.out.println(ok ? "RESULT: PASS" : "RESULT: FAIL");
        if (!ok) System.exit(1);
    }
}
