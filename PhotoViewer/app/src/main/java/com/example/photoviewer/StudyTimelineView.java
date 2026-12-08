package com.example.photoviewer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

public class StudyTimelineView extends View {
    private static final float SECONDS_PER_DAY = 86400f;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint completedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private final List<int[]> completedIntervals = new ArrayList<>();
    private int activeStartSec = -1;
    private int activeEndSec = -1;

    public StudyTimelineView(Context context) {
        super(context);
        init();
    }

    public StudyTimelineView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public StudyTimelineView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        trackPaint.setColor(Color.parseColor("#E5E7EB"));
        trackPaint.setStyle(Paint.Style.FILL);

        tickPaint.setColor(Color.parseColor("#CBD5E1"));
        tickPaint.setStrokeWidth(dp(1f));

        completedPaint.setColor(Color.parseColor("#2E7D32"));
        completedPaint.setStyle(Paint.Style.FILL);

        activePaint.setColor(Color.parseColor("#1976D2"));
        activePaint.setStyle(Paint.Style.FILL);

        labelPaint.setColor(Color.parseColor("#6B7280"));
        labelPaint.setTextSize(sp(11f));
    }

    public void setTimelineData(List<int[]> intervals, int activeStart, int activeEnd) {
        completedIntervals.clear();
        if (intervals != null) {
            completedIntervals.addAll(intervals);
        }
        this.activeStartSec = activeStart;
        this.activeEndSec = activeEnd;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float horizontalPad = dp(10f);
        float barLeft = horizontalPad;
        float barRight = getWidth() - horizontalPad;
        float barWidth = barRight - barLeft;
        if (barWidth <= 0f) return;

        float barTop = dp(4f);
        float barHeight = dp(22f);
        float barBottom = barTop + barHeight;
        float radius = dp(6f);

        // 1. 0~24시 배경 바
        rect.set(barLeft, barTop, barRight, barBottom);
        canvas.drawRoundRect(rect, radius, radius, trackPaint);

        // 2. 완료된 집중 구간 블록 (짧은 시연 구간도 보이도록 최소 3dp 폭 보장)
        float minBlockWidth = dp(3f);
        for (int[] interval : completedIntervals) {
            drawIntervalBlock(canvas, interval[0], interval[1], barLeft, barRight, barWidth, barTop, barBottom, minBlockWidth, completedPaint);
        }

        // 3. 현재 진행 중인 집중 구간 블록
        if (activeStartSec >= 0 && activeEndSec >= activeStartSec) {
            drawIntervalBlock(canvas, activeStartSec, activeEndSec, barLeft, barRight, barWidth, barTop, barBottom, minBlockWidth, activePaint);
        }

        // 4. 시간 구분선 및 하단 라벨 (0, 6, 12, 18, 24시)
        int[] hours = {0, 6, 12, 18, 24};
        float labelY = barBottom + dp(15f);
        for (int h : hours) {
            float x = barLeft + (h / 24f) * barWidth;
            if (h > 0 && h < 24) {
                canvas.drawLine(x, barTop, x, barBottom, tickPaint);
            }
            String text = h + "시";
            float textWidth = labelPaint.measureText(text);
            float textX = x - textWidth / 2f;
            if (h == 0) textX = barLeft;
            if (h == 24) textX = barRight - textWidth;
            canvas.drawText(text, textX, labelY, labelPaint);
        }
    }

    private void drawIntervalBlock(
            Canvas canvas,
            int startSec,
            int endSec,
            float barLeft,
            float barRight,
            float barWidth,
            float barTop,
            float barBottom,
            float minWidth,
            Paint paint
    ) {
        float clampedStart = Math.max(0f, Math.min(SECONDS_PER_DAY, startSec));
        float clampedEnd = Math.max(clampedStart, Math.min(SECONDS_PER_DAY, endSec));
        float x1 = barLeft + (clampedStart / SECONDS_PER_DAY) * barWidth;
        float x2 = barLeft + (clampedEnd / SECONDS_PER_DAY) * barWidth;
        if (x2 - x1 < minWidth) {
            x2 = Math.min(barRight, x1 + minWidth);
            if (x2 - x1 < minWidth) {
                x1 = Math.max(barLeft, barRight - minWidth);
            }
        }
        rect.set(x1, barTop, x2, barBottom);
        canvas.drawRoundRect(rect, dp(2f), dp(2f), paint);
    }

    private float dp(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                getResources().getDisplayMetrics()
        );
    }

    private float sp(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                value,
                getResources().getDisplayMetrics()
        );
    }
}
