package local.videoloop;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;

/**
 * Full-screen overlay holding a faint menu icon and a slide-in control panel, driven by the remote.
 *
 * The icon fades in (almost transparent) when a remote button is pressed and fades out again after
 * {@link #ICON_MS}, so unattended screens stay clean. The panel opens over the running video /
 * pattern without stopping it, and closes after {@link #AUTO_CLOSE_MS} without input.
 *
 * Menu contents are rebuilt from a {@link Content} callback each time something changes, so labels
 * always show the current state. The host activity must route keys through {@link #onKey}.
 */
final class MenuPanel extends FrameLayout {
    interface Content { void build(Page page); }

    private static final long AUTO_CLOSE_MS = 20_000;
    private static final long ICON_MS = 10_000;
    private static final float ICON_ALPHA = 0.35f;
    private static final int PANEL_DP = 400;
    private static final int SELECTED_COLOR = Color.rgb(51, 103, 214);

    /** One screen of menu items, filled in by a {@link Content} callback. */
    static final class Page {
        private final List<Item> items = new ArrayList<>();
        private int preferred = -1;

        void header(String text) { items.add(new Item(Item.HEADER, text, null)); }

        /** Read-only line (still selectable, so long pages can be scrolled). */
        void info(String label, String value) { items.add(new Item(Item.INFO, label, value)); }

        void action(String label, Runnable run) { action(label, null, run); }

        void action(String label, String value, Runnable run) {
            Item i = new Item(Item.ACTION, label, value);
            i.run = run;
            items.add(i);
        }

        /** Value changed with Left / Right (step -1 / +1); OK steps forward. */
        void choice(String label, String value, IntConsumer step) {
            Item i = new Item(Item.CHOICE, label, value);
            i.step = step;
            items.add(i);
        }

        /** Opens a sub-page; Back returns. */
        void page(String label, String value, Content sub) {
            Item i = new Item(Item.PAGE, label, value);
            i.sub = sub;
            items.add(i);
        }

        /** Start with the most recently added item selected (e.g. the current video in a list). */
        void selectLast() { preferred = items.size() - 1; }
    }

    private static final class Item {
        static final int HEADER = 0, INFO = 1, ACTION = 2, CHOICE = 3, PAGE = 4;
        final int kind;
        final String label, value;
        Runnable run;
        IntConsumer step;
        Content sub;

        Item(int kind, String label, String value) {
            this.kind = kind;
            this.label = label;
            this.value = value;
        }

        boolean selectable() { return kind != HEADER; }
    }

    private static final class Frame {
        final String title;
        final Content content;
        int selected = -1;

        Frame(String title, Content content) {
            this.title = title;
            this.content = content;
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final String rootTitle;
    private final Content root;
    private final List<Frame> stack = new ArrayList<>();
    /** Keys whose press the menu handled; their release must not reach the activity. */
    private final Set<Integer> swallowUp = new HashSet<>();
    private final List<View> rows = new ArrayList<>();
    private List<Item> items = Collections.emptyList();

    private final View icon;
    private final LinearLayout panel;
    private final LinearLayout list;
    private final ScrollView scroll;
    private final TextView title;

    private final Runnable autoClose = this::close;
    private final Runnable hideIcon;

    MenuPanel(Context context, String rootTitle, Content root) {
        super(context);
        this.rootTitle = rootTitle;
        this.root = root;
        setFocusable(false);

        icon = new IconView(context, dp(3));
        icon.setAlpha(0f);
        LayoutParams iconLp = new LayoutParams(dp(52), dp(52), Gravity.TOP | Gravity.END);
        iconLp.setMargins(0, dp(28), dp(36), 0);
        addView(icon, iconLp);
        hideIcon = () -> icon.animate().alpha(0f).setDuration(800).start();

        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.argb(228, 16, 18, 24));
        panel.setPadding(dp(20), dp(24), dp(20), dp(16));
        panel.setVisibility(GONE);

        title = new TextView(context);
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(16), 0, dp(16), dp(12));
        panel.addView(title);

        scroll = new ScrollView(context);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView hint = new TextView(context);
        hint.setText("OK select    ‹ › change    Back close");
        hint.setTextColor(Color.rgb(150, 150, 160));
        hint.setTextSize(13);
        hint.setPadding(dp(16), dp(12), dp(16), 0);
        panel.addView(hint);

        addView(panel, new LayoutParams(dp(PANEL_DP), LayoutParams.MATCH_PARENT, Gravity.END));
    }

    // ---------------------------------------------------------------- public API

    boolean isOpen() { return panel.getVisibility() == VISIBLE; }

    /** A remote button was pressed: show the faint menu icon for a while. */
    void poke() {
        if (isOpen()) return;
        icon.animate().cancel();
        icon.animate().alpha(ICON_ALPHA).setDuration(200).start();
        handler.removeCallbacks(hideIcon);
        handler.postDelayed(hideIcon, ICON_MS);
    }

    void open() {
        if (isOpen()) return;
        stack.clear();
        stack.add(new Frame(rootTitle, root));
        handler.removeCallbacks(hideIcon);
        icon.animate().cancel();
        icon.setAlpha(0f);
        panel.setVisibility(VISIBLE);
        panel.setTranslationX(dp(PANEL_DP));
        panel.animate().translationX(0).setDuration(180).start();
        render(true);
        touch();
    }

    void close() {
        handler.removeCallbacks(autoClose);
        if (!isOpen()) return;
        panel.animate().cancel();
        panel.setVisibility(GONE);
        stack.clear();
        list.removeAllViews();
        rows.clear();
    }

    /** Re-read the current state into the open page (e.g. after the video changed by itself). */
    void refresh() {
        if (isOpen()) render(false);
    }

    /**
     * Give the menu first look at every key event (call from Activity.dispatchKeyEvent).
     * Returns true if the menu consumed it.
     */
    boolean onKey(KeyEvent e) {
        int code = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_UP) {
            if (swallowUp.remove(code)) {
                if (isOpen() && (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE)) back();
                return true;
            }
            return isOpen() && handles(code);
        }
        if (!isOpen() || !handles(code)) return false;   // media keys etc. still reach the activity
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        touch();
        swallowUp.add(code);
        boolean first = e.getRepeatCount() == 0;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: move(-1); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: move(+1); break;
            case KeyEvent.KEYCODE_DPAD_LEFT: step(-1); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: step(+1); break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (first) activate();
                break;
            case KeyEvent.KEYCODE_MENU:
                if (first) close();
                break;
            default:
                break;   // Back / Escape act on release
        }
        return true;
    }

    // ---------------------------------------------------------------- navigation

    private static boolean handles(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_MENU:
                return true;
            default:
                return false;
        }
    }

    private void touch() {
        handler.removeCallbacks(autoClose);
        handler.postDelayed(autoClose, AUTO_CLOSE_MS);
    }

    private Frame top() { return stack.get(stack.size() - 1); }

    private Item current() {
        if (stack.isEmpty()) return null;
        int s = top().selected;
        return s >= 0 && s < items.size() ? items.get(s) : null;
    }

    private void back() {
        if (stack.size() > 1) {
            stack.remove(stack.size() - 1);
            render(false);
        } else {
            close();
        }
    }

    private void move(int direction) {
        if (stack.isEmpty()) return;
        Frame f = top();
        int next = nextSelectable(f.selected, direction);
        if (next < 0) return;
        f.selected = next;
        bindAll();
        scrollToSelected(false);
    }

    private void step(int direction) {
        Item it = current();
        if (it == null || it.kind != Item.CHOICE) return;
        it.step.accept(direction);
        afterChange();
    }

    private void activate() {
        Item it = current();
        if (it == null) return;
        switch (it.kind) {
            case Item.ACTION:
                it.run.run();
                afterChange();
                break;
            case Item.CHOICE:
                it.step.accept(+1);
                afterChange();
                break;
            case Item.PAGE:
                stack.add(new Frame(it.label, it.sub));
                render(true);
                break;
            default:
                break;
        }
    }

    /** The action may have closed the menu (or finished the activity); otherwise show new values. */
    private void afterChange() {
        if (isOpen() && !stack.isEmpty()) render(false);
    }

    private int nextSelectable(int from, int direction) {
        for (int i = from + direction; i >= 0 && i < items.size(); i += direction) {
            if (items.get(i).selectable()) return i;
        }
        return -1;
    }

    // ---------------------------------------------------------------- drawing

    private void render(boolean fresh) {
        Frame f = top();
        Page page = new Page();
        f.content.build(page);
        items = page.items;
        title.setText(f.title);

        if (fresh) f.selected = page.preferred;
        if (f.selected >= items.size()) f.selected = items.size() - 1;
        if (f.selected < 0 || !items.get(f.selected).selectable()) {
            int down = nextSelectable(Math.max(f.selected, -1), +1);
            f.selected = down >= 0 ? down : nextSelectable(Math.max(f.selected, 0), -1);
        }

        list.removeAllViews();
        rows.clear();
        for (Item it : items) {
            View row = makeRow(it);
            list.addView(row);
            rows.add(row);
        }
        bindAll();
        scrollToSelected(fresh);
    }

    private View makeRow(Item it) {
        Context c = getContext();
        if (it.kind == Item.HEADER) {
            TextView h = new TextView(c);
            h.setText(it.label.toUpperCase(java.util.Locale.ROOT));
            h.setTextColor(Color.rgb(140, 168, 255));
            h.setTextSize(13);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            h.setLetterSpacing(0.08f);
            h.setPadding(dp(16), dp(18), dp(16), dp(4));
            return h;
        }
        boolean info = it.kind == Item.INFO;
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(info ? 7 : 11), dp(16), dp(info ? 7 : 11));

        TextView label = new TextView(c);
        label.setText(it.label);
        label.setTextSize(info ? 15 : 18);
        label.setTextColor(info ? Color.rgb(185, 185, 195) : Color.WHITE);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);

        TextView value = new TextView(c);
        value.setTextSize(info ? 15 : 16);
        value.setTextColor(info ? Color.WHITE : Color.rgb(205, 205, 215));
        value.setGravity(Gravity.END);
        if (info) {
            value.setMaxLines(4);
            row.addView(label, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            vlp.leftMargin = dp(16);
            row.addView(value, vlp);
        } else {
            value.setSingleLine(true);
            value.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            value.setMaxWidth(dp(190));
            row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            vlp.leftMargin = dp(12);
            row.addView(value, vlp);
        }
        row.setTag(value);
        return row;
    }

    private void bindAll() {
        int selected = stack.isEmpty() ? -1 : top().selected;
        for (int i = 0; i < rows.size(); i++) {
            Item it = items.get(i);
            if (it.kind == Item.HEADER) continue;
            View row = rows.get(i);
            boolean sel = i == selected;
            if (sel) {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(SELECTED_COLOR);
                bg.setCornerRadius(dp(8));
                row.setBackground(bg);
            } else {
                row.setBackground(null);
            }
            TextView value = (TextView) row.getTag();
            String v = it.value == null ? "" : it.value;
            if (it.kind == Item.CHOICE && sel) v = "‹  " + v + "  ›";
            if (it.kind == Item.PAGE) v = v.isEmpty() ? "›" : v + "  ›";
            value.setText(v);
        }
    }

    private void scrollToSelected(boolean jump) {
        final int s = stack.isEmpty() ? -1 : top().selected;
        if (jump) scroll.scrollTo(0, 0);
        if (s < 0 || s >= rows.size()) return;
        final View row = rows.get(s);
        scroll.post(() -> {
            int pad = dp(28);
            int y = scroll.getScrollY(), h = scroll.getHeight();
            int target = -1;
            if (row.getTop() - pad < y) target = Math.max(0, row.getTop() - pad);
            else if (row.getBottom() + pad > y + h) target = row.getBottom() + pad - h;
            if (target < 0) return;
            if (jump) scroll.scrollTo(0, target); else scroll.smoothScrollTo(0, target);
        });
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** Round "hamburger" menu icon. */
    private static final class IconView extends View {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconView(Context c, int stroke) {
            super(c);
            bg.setColor(Color.argb(170, 0, 0, 0));
            bar.setColor(Color.WHITE);
            bar.setStrokeWidth(stroke);
            bar.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f, r = Math.min(w, h) / 2f;
            c.drawCircle(cx, cy, r, bg);
            float half = r * 0.42f, gap = r * 0.3f;
            for (int i = -1; i <= 1; i++) {
                c.drawLine(cx - half, cy + i * gap, cx + half, cy + i * gap, bar);
            }
        }
    }
}
