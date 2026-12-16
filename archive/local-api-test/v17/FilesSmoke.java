package smoke;

import com.android.uiautomator.core.UiObject;
import com.android.uiautomator.core.UiScrollable;
import com.android.uiautomator.core.UiSelector;
import com.android.uiautomator.testrunner.UiAutomatorTestCase;

/** External UI driver: no target instrumentation, hierarchy dumps or app-private access. */
public final class FilesSmoke extends UiAutomatorTestCase {
    private final UiSelector app = new UiSelector().packageName("com.dshtermux");
    private static final String ROOT = "Termux \u00b7 workspace / ";
    private static final String READ_ONLY = "\u53ea\u8bfb \u00b7 \u4ec5\u663e\u793a\u540d\u79f0 \u00b7 ";

    private UiObject item(String id) {
        return new UiObject(app.description("files." + id));
    }

    private UiObject directory(String leaf) throws Exception {
        assertTrue(new UiObject(app.description("files.path").text(ROOT)).waitForExists(5000));
        assertTrue(new UiObject(app.description("files.status").textStartsWith(READ_ONLY)).waitForExists(20000));
        assertFalse(item("new").exists());
        UiSelector selector = app.description("files.dir:" + leaf).text("\u76ee\u5f55   /   " + leaf);
        UiObject row = new UiObject(selector);
        if (!row.exists()) {
            UiScrollable list = new UiScrollable(app.className("android.widget.ScrollView").scrollable(true));
            assertTrue(list.exists() && list.scrollIntoView(selector));
        }
        assertTrue(row.isClickable() && !row.getVisibleBounds().isEmpty());
        return row;
    }

    public void testEnter() throws Exception {
        String leaf = getParams().getString("leaf");
        assertTrue(new UiObject(app.className("android.widget.TextView").text("DSH / \u539f\u751f\u5de5\u4f5c\u533a")).waitForExists(5000));
        UiObject tab = new UiObject(app.className("android.widget.Button").text("\u6587\u4ef6"));
        assertTrue(tab.waitForExists(5000) && tab.click());
        assertTrue(directory(leaf).click());
        assertTrue(new UiObject(app.description("files.path").text(ROOT + leaf)).waitForExists(5000));
        assertTrue(new UiObject(app.description("files.status").text(READ_ONLY + "\u6ca1\u6709\u53ef\u6d4f\u89c8\u7684\u9879\u76ee")).waitForExists(20000));
    }

    public void testRefresh() throws Exception {
        String leaf = getParams().getString("leaf"), name = getParams().getString("marker");
        UiObject path = new UiObject(app.description("files.path").text(ROOT + leaf));
        UiObject row = new UiObject(app.description("files.file:" + name).text("\u6587\u4ef6   \u00b7   " + name));
        assertTrue(path.exists());
        assertFalse(row.exists());
        assertTrue(item("refresh").click());
        assertTrue(row.waitForExists(20000) && !row.getVisibleBounds().isEmpty());
        assertFalse(row.isClickable());
        assertTrue(row.click()); // Physical tap, even though the names-only row has no click action.
        getUiDevice().waitForIdle();
        assertTrue(path.exists() && row.exists());
        assertFalse(item("editor").exists() || item("save").exists() || item("new").exists());
        assertFalse(new UiObject(app.className("android.widget.EditText")).exists());
        assertTrue(item("up").click());
        directory(leaf);
        assertFalse(item("up").isEnabled());
    }
}
