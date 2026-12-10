package com.eightmeter.app.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

public final class UiKit {

    public static final int COLOR_BG = Color.parseColor("#F4F6FA");
    public static final int COLOR_CARD = Color.parseColor("#FFFFFF");
    public static final int COLOR_PRIMARY = Color.parseColor("#1668E0");
    public static final int COLOR_PRIMARY_LIGHT = Color.parseColor("#EBF3FF");
    public static final int COLOR_SUCCESS = Color.parseColor("#0D9488");
    public static final int COLOR_SUCCESS_BG = Color.parseColor("#E6F7F5");
    public static final int COLOR_WARN = Color.parseColor("#D97706");
    public static final int COLOR_WARN_BG = Color.parseColor("#FEF3C7");
    public static final int COLOR_DANGER = Color.parseColor("#DC2626");
    public static final int COLOR_DANGER_BG = Color.parseColor("#FEE2E2");
    public static final int COLOR_TEXT = Color.parseColor("#111827");
    public static final int COLOR_SUBTEXT = Color.parseColor("#6B7280");
    public static final int COLOR_BORDER = Color.parseColor("#E5E7EB");
    public static final int COLOR_INPUT_BG = Color.parseColor("#F9FAFB");

    private UiKit() {}

    public static int dp(Context ctx, int dp) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics());
    }

    public static GradientDrawable roundedRect(int fillColor, int radiusDp, int strokeColor, int strokeDp, Context ctx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp(ctx, radiusDp));
        if (strokeDp > 0) {
            d.setStroke(dp(ctx, strokeDp), strokeColor);
        }
        return d;
    }

    public static LinearLayout makeCard(Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundedRect(COLOR_CARD, 16, COLOR_BORDER, 1, ctx));
        int p = dp(ctx, 16);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 12);
        card.setLayoutParams(lp);
        card.setElevation(dp(ctx, 1));
        return card;
    }

    public static TextView makeSectionTitle(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(COLOR_TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 10);
        tv.setLayoutParams(lp);
        return tv;
    }

    public static TextView makeHintText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(COLOR_SUBTEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setLineSpacing(dp(ctx, 2), 1.0f);
        return tv;
    }

    public static TextView makeBadge(Context ctx, String text, int textColor, int bgColor) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setBackground(roundedRect(bgColor, 100, 0, 0, ctx));
        tv.setPadding(dp(ctx, 10), dp(ctx, 4), dp(ctx, 10), dp(ctx, 4));
        return tv;
    }

    public static Button makeButton(Context ctx, String text, int bgColor, int textColor) {
        Button btn = new Button(ctx);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setBackground(roundedRect(bgColor, 12, 0, 0, ctx));
        btn.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12));
        btn.setMinHeight(dp(ctx, 46));
        btn.setStateListAnimator(null);
        return btn;
    }

    public static Button makeOutlineButton(Context ctx, String text, int accentColor) {
        Button btn = new Button(ctx);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextColor(accentColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setBackground(roundedRect(COLOR_CARD, 12, accentColor, 1, ctx));
        btn.setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 10));
        btn.setMinHeight(dp(ctx, 42));
        btn.setStateListAnimator(null);
        return btn;
    }

    public static LinearLayout makeMetricTile(Context ctx, String label, String value) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(roundedRect(COLOR_INPUT_BG, 12, COLOR_BORDER, 1, ctx));
        box.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10));

        TextView tvVal = new TextView(ctx);
        tvVal.setText(value);
        tvVal.setTextColor(COLOR_TEXT);
        tvVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tvVal.setTypeface(Typeface.DEFAULT_BOLD);

        TextView tvLbl = new TextView(ctx);
        tvLbl.setText(label);
        tvLbl.setTextColor(COLOR_SUBTEXT);
        tvLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 2);
        tvLbl.setLayoutParams(lp);

        box.addView(tvVal);
        box.addView(tvLbl);
        return box;
    }

    public static LinearLayout makeTwoColRow(Context ctx, View left, View right) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(ctx, 8);
        row.setLayoutParams(rlp);

        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = dp(ctx, 6);
        left.setLayoutParams(lp1);

        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = dp(ctx, 6);
        right.setLayoutParams(lp2);

        row.addView(left);
        row.addView(right);
        return row;
    }

    public static EditText makeNumberInputRow(Context ctx, LinearLayout parent, String label, String value, String unit, boolean decimal) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(ctx, 10);
        row.setLayoutParams(rlp);

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(COLOR_TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setPadding(0, 0, dp(ctx, 8), 0);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        EditText et = new EditText(ctx);
        et.setText(value);
        et.setTextColor(COLOR_TEXT);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        et.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        et.setInputType(decimal
                ? (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL)
                : InputType.TYPE_CLASS_NUMBER);
        et.setBackground(roundedRect(COLOR_INPUT_BG, 8, COLOR_BORDER, 1, ctx));
        et.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(dp(ctx, 100), ViewGroup.LayoutParams.WRAP_CONTENT);
        et.setLayoutParams(elp);

        row.addView(tv);
        row.addView(et);

        if (unit != null && !unit.isEmpty()) {
            TextView tu = new TextView(ctx);
            tu.setText(unit);
            tu.setTextColor(COLOR_SUBTEXT);
            tu.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(dp(ctx, 36), ViewGroup.LayoutParams.WRAP_CONTENT);
            ulp.leftMargin = dp(ctx, 6);
            tu.setLayoutParams(ulp);
            row.addView(tu);
        }

        parent.addView(row);
        return et;
    }

    public static Switch makeSwitchRow(Context ctx, LinearLayout parent, String title, String subtitle, boolean checked) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(ctx, 10);
        row.setLayoutParams(rlp);

        LinearLayout textBox = new LinearLayout(ctx);
        textBox.setOrientation(LinearLayout.VERTICAL);
        textBox.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextColor(COLOR_TEXT);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        textBox.addView(tvTitle);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvSub = new TextView(ctx);
            tvSub.setText(subtitle);
            tvSub.setTextColor(COLOR_SUBTEXT);
            tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            textBox.addView(tvSub);
        }

        Switch sw = new Switch(ctx);
        sw.setChecked(checked);

        row.addView(textBox);
        row.addView(sw);
        parent.addView(row);
        return sw;
    }
}
