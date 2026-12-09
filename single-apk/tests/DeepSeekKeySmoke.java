package smoke;

import android.graphics.Rect;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import com.android.uiautomator.core.UiObject;
import com.android.uiautomator.core.UiSelector;
import com.android.uiautomator.testrunner.UiAutomatorTestCase;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.util.Arrays;

/** Guest-only UI driver. The test key arrives on stdin and is never printed. */
public final class DeepSeekKeySmoke extends UiAutomatorTestCase {
    public void testEnterMaskedKey() {
        char[] chars = new char[160];
        String phase = "masked form";
        try {
            UiSelector app = new UiSelector().packageName("com.termux");
            UiObject title = new UiObject(app.description("Enter API key"));
            UiObject field = new UiObject(app.className("android.widget.EditText"));
            if (!title.exists() || !new UiObject(app.description("Show")).exists() ||
                !field.exists() || !field.getText().isEmpty()) throw new Exception();

            phase = "key input";
            FileInputStream in = new FileInputStream(FileDescriptor.in);
            int n = 0;
            for (int c; (c = in.read()) != -1 && c != '\n'; ) {
                if (n == chars.length || !((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') ||
                    (c >= '0' && c <= '9') || c == '-' || c == '_')) throw new Exception();
                chars[n++] = (char)c;
            }
            if (n < 16 || !field.click()) throw new Exception();
            char[] exact = Arrays.copyOf(chars, n);
            KeyEvent[] events;
            try {
                events = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(exact);
            } finally {
                Arrays.fill(exact, '\0');
            }
            if (events == null) throw new Exception();
            for (KeyEvent e : events) {
                int code = e.getKeyCode();
                if (e.getAction() == KeyEvent.ACTION_DOWN && code != KeyEvent.KEYCODE_SHIFT_LEFT &&
                    code != KeyEvent.KEYCODE_SHIFT_RIGHT && !getUiDevice().pressKeyCode(code, e.getMetaState()))
                    throw new Exception();
            }
            if (field.getText().length() != n) throw new Exception();

            phase = "save";
            UiObject save = new UiObject(app.description("Save"));
            if (!save.isEnabled()) throw new Exception();
            Rect bounds = save.getVisibleBounds();
            if (bounds.isEmpty() || !getUiDevice().click(bounds.centerX(), bounds.centerY()) ||
                !title.waitUntilGone(12000)) throw new Exception();

            phase = "account readback";
            UiObject account = new UiObject(app.descriptionContains("DeepSeek API Key"));
            if (!account.waitForExists(3000) || account.getContentDescription().contains("Not set"))
                throw new Exception();
        } catch (Exception e) {
            throw new AssertionError("DeepSeek key form failed at " + phase);
        } finally {
            Arrays.fill(chars, '\0');
        }
        System.out.println("DSH_KEY_FORM_VERIFIED");
    }
}
