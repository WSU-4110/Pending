package com.pending.ui;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

/** Keeps the verification form reachable above the IME without following every caret move. */
public class VerificationScrollView extends NestedScrollView {
    private boolean imeVisible;

    public VerificationScrollView(Context context, AttributeSet attrs) {
        super(context, attrs);
        ViewCompat.setOnApplyWindowInsetsListener(this, (view, insets) -> {
            // Android 15+ enforces edge-to-edge for this app. Older windows already resize
            // their content above the keyboard and keep it within the system bars.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                        | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
                setPadding(safe.left, safe.top, safe.right, safe.bottom);
            }
            boolean visible = insets.isVisible(WindowInsetsCompat.Type.ime());
            if (visible && !imeVisible) revealCodeAfterLayout();
            imeVisible = visible;
            return insets;
        });
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        ViewCompat.requestApplyInsets(this);
    }

    @Override
    public void requestChildFocus(View child, View focused) {
        super.requestChildFocus(child, focused);
        if (focused instanceof VerificationCodeInput) revealCodeAfterLayout();
    }

    @Override
    public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
        if (imeVisible && findFocus() instanceof VerificationCodeInput) return false;
        return super.requestChildRectangleOnScreen(child, rectangle, immediate);
    }

    public void revealAfterLayout(View view) {
        OneShotPreDrawListener.add(this, () -> reveal(view));
    }

    private void revealCodeAfterLayout() {
        OneShotPreDrawListener.add(this, () -> {
            View focused = findFocus();
            if (focused instanceof VerificationCodeInput) reveal(focused);
        });
    }

    private void reveal(View view) {
        Rect bounds = new Rect(0, 0, view.getWidth(), view.getHeight());
        offsetDescendantRectToMyCoords(view, bounds);
        int margin = Math.round(8 * getResources().getDisplayMetrics().density);
        int visibleTop = getScrollY() + getPaddingTop();
        int visibleBottom = getScrollY() + getHeight() - getPaddingBottom();
        if (bounds.bottom + margin > visibleBottom) {
            scrollBy(0, bounds.bottom + margin - visibleBottom);
        } else if (bounds.top - margin < visibleTop) {
            scrollBy(0, bounds.top - margin - visibleTop);
        }
    }
}
