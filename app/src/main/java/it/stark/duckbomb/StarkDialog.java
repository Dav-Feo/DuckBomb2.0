package it.stark.duckbomb;

import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;

/** Shared presentation for local app dialogs and status notifications. */
public final class StarkDialog {
    private static final int PANEL = Color.rgb(13, 17, 23);
    private static final int FIELD = Color.rgb(22, 27, 34);
    private static final int NEUTRAL = Color.rgb(33, 38, 45);
    private static final int MUTED = Color.rgb(139, 148, 158);
    public enum Level {
        NORMAL("SYSTEM CONTROL", 0xFF91AA78, 0xFF263225, 0xFF35472D),
        CAUTION("SYSTEM CAUTION", 0xFFE5BA68, 0xFF392F20, 0xFF594525),
        WARNING("SYSTEM WARNING", 0xFFFF7777, 0xFF392222, 0xFF632C2C);
        final String label;
        final int accent, header, action;
        Level(String label, int accent, int header, int action) {
            this.label = label; this.accent = accent; this.header = header; this.action = action;
        }
    }
    private StarkDialog() {}

    public static Builder builder(Context context, Level level, CharSequence title) {
        return new Builder(context, level, title);
    }

    public static final class Builder {
        private final AlertDialog.Builder delegate;
        private final Context context;
        private final Level level;
        private boolean input;
        private Builder(Context context, Level level, CharSequence title) {
            this.context = context;
            this.level = level;
            // AppCompat's dark alert theme retains its standard accessibility and dialog behavior.
            delegate = new AlertDialog.Builder(context, androidx.appcompat.R.style.Theme_AppCompat_Dialog_Alert);
            delegate.setTitle(title);
            delegate.setCustomTitle(header(delegate.getContext(), level, title));
        }
        public Builder setMessage(CharSequence message) { delegate.setMessage(message); return this; }
        public Builder setCustomContent(View view) { delegate.setView(view); return this; }
        public Builder setView(EditText field) {
            input = true;
            field.setTextColor(Color.WHITE);
            field.setHintTextColor(MUTED);
            field.setBackgroundTintList(null);
            field.setBackground(rounded(context, FIELD, 5));
            field.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
            field.setMinHeight(dp(context, 48));
            LinearLayout holder = new LinearLayout(context);
            holder.setOrientation(LinearLayout.VERTICAL);
            holder.setPadding(dp(context, 24), dp(context, 8), dp(context, 24), dp(context, 8));
            holder.addView(field, new LinearLayout.LayoutParams(-1, -2));
            delegate.setView(holder);
            return this;
        }
        public Builder setPositiveButton(CharSequence label, DialogInterface.OnClickListener action) {
            delegate.setPositiveButton(label, action); return this;
        }
        public Builder setNegativeButton(CharSequence label, DialogInterface.OnClickListener action) {
            delegate.setNegativeButton(label, action); return this;
        }
        public Builder setNeutralButton(CharSequence label, DialogInterface.OnClickListener action) {
            delegate.setNeutralButton(label, action); return this;
        }
        public Builder setItems(CharSequence[] items, DialogInterface.OnClickListener action) {
            delegate.setItems(items, action); return this;
        }
        public AlertDialog create() {
            AlertDialog dialog = delegate.create();
            if (input && dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
            return dialog;
        }
        public AlertDialog show() {
            AlertDialog dialog = create();
            StarkDialog.show(dialog, level);
            return dialog;
        }
    }

    /** Also usable with input dialogs that set their own OnShowListener for validation. */
    public static void show(AlertDialog dialog, Level level) {
        dialog.show();
        Context c = dialog.getContext();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(rounded(c, PANEL, 6));
            window.setDimAmount(0.72f);
            int available = c.getResources().getDisplayMetrics().widthPixels - dp(c, 32);
            window.setLayout(Math.max(1, Math.min(available, dp(c, 560))), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        TextView message = dialog.findViewById(android.R.id.message);
        if (message != null) { message.setTextColor(Color.WHITE); message.setTextSize(15); }
        styleButton(dialog.getButton(DialogInterface.BUTTON_POSITIVE), c, level.action);
        styleButton(dialog.getButton(DialogInterface.BUTTON_NEGATIVE), c, NEUTRAL);
        styleButton(dialog.getButton(DialogInterface.BUTTON_NEUTRAL), c, Level.WARNING.action);
        if (dialog.getListView() != null) {
            dialog.getListView().setDivider(new android.graphics.drawable.ColorDrawable(NEUTRAL));
            dialog.getListView().setDividerHeight(dp(c, 1));
        }
    }

    private static String localizedLevel(Context c, Level level) {
        switch (level) {
            case CAUTION: return c.getString(R.string.stark_l10n_124);
            case WARNING: return c.getString(R.string.stark_l10n_125);
            default: return c.getString(R.string.stark_l10n_123);
        }
    }

    private static View header(Context c, Level level, CharSequence title) {
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(level.header);
        bar.setPadding(dp(c, 16), dp(c, 11), dp(c, 16), dp(c, 11));
        TextView mark = text(c, level == Level.NORMAL ? "●" : "▲", 14, level.accent, true);
        mark.setPadding(0, 0, dp(c, 10), 0);
        bar.addView(mark);
        TextView tag = text(c, localizedLevel(c, level), 12, level.accent, true);
        tag.setLetterSpacing(0.08f);
        bar.addView(tag, new LinearLayout.LayoutParams(0, -2, 1));
        TextView orbital = text(c, "ORBITAL", 11, level.accent, true);
        bar.addView(orbital);
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(c, 24), dp(c, 14), dp(c, 24), dp(c, 4));
        TextView heading = text(c, title, 22, Color.WHITE, true);
        body.addView(heading);
        TextView brand = text(c, c.getString(R.string.stark_l10n_126), 10, MUTED, true);
        brand.setLetterSpacing(0.06f);
        brand.setPadding(0, dp(c, 5), 0, dp(c, 10));
        body.addView(brand);
        View line = new View(c); line.setBackgroundColor(level.header);
        body.addView(line, new LinearLayout.LayoutParams(-1, dp(c, 1)));
        root.addView(body, new LinearLayout.LayoutParams(-1, -2));
        return root;
    }

    private static void styleButton(Button button, Context c, int background) {
        if (button == null || button.getVisibility() != View.VISIBLE) return;
        button.setTextColor(Color.WHITE);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setAllCaps(true);
        button.setTextSize(13);
        button.setBackgroundTintList(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),
                rounded(c, background, 5), null));
        button.setMinimumHeight(dp(c, 44));
        button.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
        ViewGroup.LayoutParams p = button.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) p;
            margins.setMarginStart(dp(c, 6));
            margins.topMargin = dp(c, 3);
            margins.bottomMargin = dp(c, 3);
            button.setLayoutParams(margins);
        }
    }

    /** Styled foreground status message on the target Android 10 tablet. */
    @SuppressWarnings("deprecation")
    public static void toast(Context c, CharSequence message, int duration, Level level) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            Toast.makeText(c, message, duration).show();
            return;
        }
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(rounded(c, FIELD, 5));
        row.setPadding(dp(c, 12), dp(c, 10), dp(c, 16), dp(c, 10));
        View bar = new View(c); bar.setBackgroundColor(level.accent);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(c, 3), dp(c, 34));
        bp.rightMargin = dp(c, 12); row.addView(bar, bp);
        LinearLayout body = new LinearLayout(c); body.setOrientation(LinearLayout.VERTICAL);
        body.addView(text(c, localizedLevel(c, level), 10, level.accent, true));
        TextView content = text(c, message, 14, Color.WHITE, false);
        content.setMaxWidth(dp(c, 420)); body.addView(content);
        row.addView(body);
        Toast toast = new Toast(c.getApplicationContext());
        toast.setView(row); toast.setDuration(duration);
        toast.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, dp(c, 38));
        toast.show();
    }
    private static TextView text(Context c, CharSequence value, int sp, int color, boolean bold) {
        TextView t = new TextView(c); t.setText(value); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }
    private static GradientDrawable rounded(Context c, int color, int radius) {
        GradientDrawable bg = new GradientDrawable(); bg.setColor(color); bg.setCornerRadius(dp(c, radius)); return bg;
    }
    private static int dp(Context c, int value) { return Math.round(value * c.getResources().getDisplayMetrics().density); }
}
