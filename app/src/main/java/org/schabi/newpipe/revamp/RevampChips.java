package org.schabi.newpipe.revamp;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.schabi.newpipe.R;
import org.schabi.newpipe.util.ThemeHelper;

/**
 * NewPipe Revamp: the rounded "chips" of the YouTube app (filters, topics).
 */
public final class RevampChips {
    private RevampChips() { }

    /**
     * Makes a chip.
     *
     * @param ctx      a themed context
     * @param text     what it says
     * @param selected selected chips are filled with the text colour
     * @param onClick  what it does
     * @return the chip, ready to add to a horizontal row
     */
    @NonNull
    public static TextView make(@NonNull final Context ctx, @NonNull final CharSequence text,
                                final boolean selected, @NonNull final Runnable onClick) {
        final float dp = ctx.getResources().getDisplayMetrics().density;
        final int strong = ThemeHelper.resolveColorFromAttr(ctx, R.attr.actionColor);
        final int bg = ThemeHelper.resolveColorFromAttr(ctx, android.R.attr.windowBackground);
        final int chip = ThemeHelper.resolveColorFromAttr(ctx, R.attr.revamp_chip_color);
        final TextView view = new TextView(ctx);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setGravity(Gravity.CENTER);
        view.setSingleLine(true);
        view.setPadding((int) (12 * dp), 0, (int) (12 * dp), 0);
        view.setTextColor(selected ? bg : strong);
        final GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(8 * dp);
        shape.setColor(selected ? strong : chip);
        view.setBackground(shape);
        final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, (int) (32 * dp));
        params.setMarginEnd((int) (8 * dp));
        view.setLayoutParams(params);
        view.setSelected(selected);
        view.setOnClickListener(v -> onClick.run());
        return view;
    }
}
