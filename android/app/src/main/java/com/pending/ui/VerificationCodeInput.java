package com.pending.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.util.AttributeSet;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import androidx.appcompat.widget.AppCompatEditText;
import androidx.core.content.ContextCompat;

import com.pending.R;

/** Six visual cells backed by one native editable value and selection. */
public class VerificationCodeInput extends AppCompatEditText {
    private static final int CODE_LENGTH = 6;

    private final Paint cellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cellBounds = new RectF();
    private final float gap = dp(8);
    private final float cornerRadius = dp(14);
    private final int pink = ContextCompat.getColor(getContext(), R.color.verification_pink);
    private final int neutral = ContextCompat.getColor(getContext(), R.color.auth_white);
    private final int outline = ContextCompat.getColor(getContext(), R.color.verification_outline);
    private final int focusOutline = ContextCompat.getColor(getContext(), R.color.verification_focus);

    public VerificationCodeInput(Context context, AttributeSet attrs) {
        super(context, attrs);
        DigitsKeyListener digits = DigitsKeyListener.getInstance("0123456789");
        setKeyListener(digits);
        setFilters(new InputFilter[]{digits, new InputFilter.LengthFilter(CODE_LENGTH)});
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            setAutofillHints("smsOTPCode");
        }
    }

    public boolean hasCompleteCode() {
        CharSequence code = getText();
        if (code == null || code.length() != CODE_LENGTH) return false;
        for (int index = 0; index < code.length(); index++) {
            char digit = code.charAt(index);
            if (digit < '0' || digit > '9') return false;
        }
        return true;
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        InputConnection connection = super.onCreateInputConnection(outAttrs);
        if (connection != null) {
            // Ask the IME for a digits-only PIN keypad while keeping the native field's text visible.
            outAttrs.inputType = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        }
        return connection;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int square = Math.round(cellWidth(width));
        // The cells share the available width. Keep the editable touch target at least 48dp tall.
        int height = Math.max(Math.round(dp(48)), square);
        // Use native text tracking so the caret, selection, and clipboard stay with the editable.
        float glyphWidth = digitWidth();
        float tracking = (cellWidth(width) + gap - glyphWidth) / getTextSize();
        if (getLetterSpacing() != tracking) setLetterSpacing(tracking);
        int left = Math.round((cellWidth(width) - glyphWidth) / 2);
        if (getPaddingLeft() != left) setPadding(left, 0, 0, 0);
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    private float digitWidth() {
        Paint glyphPaint = new Paint(getPaint());
        glyphPaint.setLetterSpacing(0);
        return glyphPaint.measureText("0");
    }

    @Override
    public int getOffsetForPosition(float x, float y) {
        if (getWidth() == 0 || getText() == null) return super.getOffsetForPosition(x, y);
        int cell = (int) ((x + gap / 2) / (cellWidth(getWidth()) + gap));
        return Math.max(0, Math.min(cell, getText().length()));
    }

    @Override
    protected void onSelectionChanged(int start, int end) {
        super.onSelectionChanged(start, end);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float size = cellWidth(getWidth());
        float top = (getHeight() - size) / 2;
        int active = Math.min(CODE_LENGTH - 1, Math.max(0, getSelectionEnd()));
        int saved = canvas.save();
        canvas.translate(getScrollX(), getScrollY());
        for (int index = 0; index < CODE_LENGTH; index++) {
            float left = index * (size + gap);
            cellBounds.set(left + dp(1), top + dp(1), left + size - dp(1), top + size - dp(1));
            cellPaint.setStyle(Paint.Style.FILL);
            cellPaint.setColor(index % 2 == 0 ? pink : neutral);
            canvas.drawRoundRect(cellBounds, cornerRadius, cornerRadius, cellPaint);

            boolean focused = isFocused() && index == active;
            cellPaint.setStyle(Paint.Style.STROKE);
            cellPaint.setStrokeWidth(dp(focused ? 2 : 1));
            cellPaint.setColor(focused ? focusOutline : outline);
            canvas.drawRoundRect(cellBounds, cornerRadius, cornerRadius, cellPaint);
        }
        canvas.restoreToCount(saved);
        super.onDraw(canvas);
    }

    private float cellWidth(int width) {
        return Math.max(1, (width - (CODE_LENGTH - 1) * gap) / CODE_LENGTH);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
