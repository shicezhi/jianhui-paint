package com.jianhui.paint;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

/**
 * 工具链 hello-world：只放一个 TextView，用来验证 javac -> d8 -> axml -> zip -> apksig 全链路。
 */
public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView tv = new TextView(this);
        tv.setText("简绘 hello");
        tv.setTextSize(32f);
        tv.setGravity(Gravity.CENTER);
        setContentView(tv);
    }
}
