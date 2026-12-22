package com.framerush.recorder;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;
public class MainActivity extends BridgeActivity {
    @Override public void onCreate(Bundle savedInstanceState) {
        registerPlugin(FrameRushRecorderPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
