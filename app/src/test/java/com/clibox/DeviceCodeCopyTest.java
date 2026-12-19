package com.clibox;

import android.content.*;
import android.os.Build;
import android.view.*;
import android.widget.Button;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowToast;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,28,33})
// The JVM clipboard tests use no network. Use the JDK provider on ARM64 hosts.
@ConscryptMode(ConscryptMode.Mode.OFF)
public class DeviceCodeCopyTest {
    @Before public void useDeclaredWindowPermission() throws Exception {
        if(Build.VERSION.SDK_INT<31) return;
        var app=RuntimeEnvironment.getApplication();
        var info=app.getPackageManager().getPackageInfo(app.getPackageName(),
                android.content.pm.PackageManager.GET_PERMISSIONS);
        String permission=android.Manifest.permission.HIDE_OVERLAY_WINDOWS;
        assertTrue(java.util.Arrays.asList(info.requestedPermissions).contains(permission));
        // Robolectric does not automatically grant this normal install-time permission.
        Shadows.shadowOf(app).grantPermissions(permission);
    }

    private Button findCopy(View v) {
        if(v instanceof Button && "複製裝置碼".equals(v.getContentDescription())) return (Button)v;
        if(v instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++) {
                Button match=findCopy(g.getChildAt(i));
                if(match!=null) return match;
            }
        }
        return null;
    }

    @Test public void onlyCopiesCurrentCodeAfterExplicitTap() {
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity screen=controller.get();
            Box box=screen.box;
            ClipboardManager clipboard=screen.getSystemService(ClipboardManager.class);
            clipboard.setPrimaryClip(ClipData.newPlainText("existing","untouched"));
            assertNull(findCopy(screen.page));
            box.busy=true;
            box.status="等待授權";
            box.loginUrl="https://example.invalid/device";
            box.deviceCode="DEMO-ONLY";
            box.refresh();
            Button copy=findCopy(screen.page);
            assertNotNull(copy);
            assertEquals("untouched",clipboard.getPrimaryClip().getItemAt(0).getText());
            assertTrue(copy.performClick());
            ClipData clip=clipboard.getPrimaryClip();
            assertEquals(1,clip.getItemCount());
            assertEquals("DEMO-ONLY",clip.getItemAt(0).getText());
            assertTrue(clip.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE"));
            if(Build.VERSION.SDK_INT<33) assertEquals("已複製裝置碼",ShadowToast.getTextOfLatestToast());
            else assertEquals(0,ShadowToast.shownToastCount());
        }
    }

    @Test public void obsoleteAndCanceledButtonsDoNotOverwriteClipboard() {
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity screen=controller.get();
            Box box=screen.box;
            ClipboardManager clipboard=screen.getSystemService(ClipboardManager.class);
            box.busy=true;
            box.status="等待授權";
            box.deviceCode="SAMPLE-A";
            box.refresh();
            Button previous=findCopy(screen.page);
            box.deviceCode="SAMPLE-B";
            box.refresh();
            Button current=findCopy(screen.page);
            clipboard.setPrimaryClip(ClipData.newPlainText("existing","untouched"));
            previous.performClick();
            assertEquals("untouched",clipboard.getPrimaryClip().getItemAt(0).getText());
            box.cancel();
            assertNull(findCopy(screen.page));
            current.performClick();
            assertEquals("untouched",clipboard.getPrimaryClip().getItemAt(0).getText());
        }
    }
}
