package com.hippo.ehviewer.widget;

import android.graphics.Color;
import android.widget.TextView;

import com.hippo.ehviewer.client.EhUtils;

/** Use the same opaque category swatch on cards and detail headers in every theme. */
public final class CategoryLabel {
    private CategoryLabel() {}

    public static void bind(TextView view, int category) {
        bind(view, EhUtils.getCategory(category), EhUtils.getCategoryColor(category));
    }

    public static void bind(TextView view, String label, int background) {
        view.setText(label);
        view.setBackgroundColor(background);
        view.setTextColor(foreground(background));
    }

    static int foreground(int background) {
        // Compare white and black contrast ratios in linear sRGB.
        double luminance = 0.2126 * linear(background >> 16)
                + 0.7152 * linear(background >> 8) + 0.0722 * linear(background);
        double white = 1.05 / (luminance + 0.05);
        double black = (luminance + 0.05) / 0.05;
        return black > white ? Color.BLACK : Color.WHITE;
    }

    private static double linear(int channel) {
        double value = (channel & 0xff) / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }
}
