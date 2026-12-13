// SPDX-License-Identifier: GPL-2.0-only
// Copyright (C) 2026 EomukP (AHALLE modifications)
package io.github.eomukp.ahalle;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small view helpers for the card screens; colors are fixed so both themes read the same. */
final class Ui {
    private Ui() {}
    static final int TEAL = 0xFF0F766E, MINT = 0xFF5EEAD4, VIOLET = 0xFF5A3CC8, INK = 0xFF1E1B4B;

    static int dp(Context c, int value) { return Math.round(value * c.getResources().getDisplayMetrics().density); }
    static int themeColor(Context c, int attr) {
        TypedValue value = new TypedValue();
        if (!c.getTheme().resolveAttribute(attr, value, true)) return 0xFF808080;
        if (value.resourceId != 0) {
            try { return c.getColorStateList(value.resourceId).getDefaultColor(); } catch (Exception ignored) { }
        }
        return value.data;
    }
    static GradientDrawable box(Context c, int color, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color); shape.setCornerRadius(dp(c, radiusDp)); return shape;
    }
    static GradientDrawable gradient(Context c, int from, int to, int radiusDp) {
        GradientDrawable shape = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {from, to});
        shape.setCornerRadius(dp(c, radiusDp)); return shape;
    }
    static TextView text(Context c, String value, int sp, int color, boolean bold) {
        TextView view = new TextView(c);
        view.setText(T.t(value)); view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }
    static LinearLayout column(Context c) {
        LinearLayout box = new LinearLayout(c); box.setOrientation(LinearLayout.VERTICAL); return box;
    }
    static LinearLayout row(Context c) {
        LinearLayout box = new LinearLayout(c); box.setOrientation(LinearLayout.HORIZONTAL); box.setGravity(Gravity.CENTER_VERTICAL); return box;
    }
    /** A rounded surface that follows the system theme. */
    static LinearLayout card(Context c, int radiusDp, int padDp) {
        LinearLayout box = column(c);
        int dark = (c.getResources().getConfiguration().uiMode & 0x30) == 0x20 ? 1 : 0;
        box.setBackground(box(c, dark == 1 ? 0xFF1F1F23 : 0xFFF3F3F6, radiusDp));
        box.setPadding(dp(c, padDp), dp(c, padDp), dp(c, padDp), dp(c, padDp));
        return box;
    }
    static boolean dark(Context c) { return (c.getResources().getConfiguration().uiMode & 0x30) == 0x20; }
    static int surface(Context c) { return dark(c) ? 0xFF1F1F23 : 0xFFF3F3F6; }
    static int surfaceHigh(Context c) { return dark(c) ? 0xFF2D2D33 : 0xFFE4E4EA; }
    static LinearLayout.LayoutParams params(Context c, int width, int height, int marginDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, height);
        p.setMargins(dp(c, marginDp), dp(c, marginDp), dp(c, marginDp), dp(c, marginDp)); return p;
    }
    static TextView chip(Context c, String value, int background, int foreground) {
        TextView view = text(c, value, 11, foreground, true);
        view.setBackground(box(c, background, 12));
        view.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
        return view;
    }
    static void tap(View view, Runnable action) {
        if (action == null) return;
        view.setClickable(true); view.setOnClickListener(v -> action.run());
    }
}
