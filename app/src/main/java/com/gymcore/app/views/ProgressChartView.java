package com.gymcore.app.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.gymcore.app.R;

import java.util.Locale;

public class ProgressChartView extends View {

    private double prevValue = 0.0;
    private double currValue = 0.0;
    private boolean hasPrevious = false;
    private String prevLabel = "Anterior";
    private String currLabel = "Actual";
    private String unitSuffix = "kg";

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPrevPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotCurrPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textValuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ProgressChartView(Context context) {
        super(context);
        init(context);
    }

    public ProgressChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        float density = getResources().getDisplayMetrics().density;

        gridPaint.setColor(ContextCompat.getColor(context, R.color.surface_elevated));
        gridPaint.setStrokeWidth(1.2f * density);
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setPathEffect(new DashPathEffect(new float[]{6f * density, 6f * density}, 0));

        linePaint.setStrokeWidth(3f * density);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeCap(Paint.Cap.ROUND);

        fillPaint.setStyle(Paint.Style.FILL);

        dotPrevPaint.setColor(ContextCompat.getColor(context, R.color.pastel_gray));
        dotPrevPaint.setStyle(Paint.Style.FILL);

        dotCurrPaint.setStyle(Paint.Style.FILL);

        textLabelPaint.setColor(ContextCompat.getColor(context, R.color.text_muted));
        textLabelPaint.setTextSize(11f * density);
        textLabelPaint.setTextAlign(Paint.Align.CENTER);

        textValuePaint.setColor(ContextCompat.getColor(context, R.color.text_white));
        textValuePaint.setTextSize(12f * density);
        textValuePaint.setFakeBoldText(true);
        textValuePaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setData(double prevValue, double currValue, boolean hasPrevious,
                        String prevLabel, String currLabel, String unitSuffix) {
        this.prevValue = Math.max(0.0, prevValue);
        this.currValue = Math.max(0.0, currValue);
        this.hasPrevious = hasPrevious;
        this.prevLabel = (prevLabel != null && !prevLabel.isEmpty()) ? prevLabel : "Anterior";
        this.currLabel = (currLabel != null && !currLabel.isEmpty()) ? currLabel : "Actual";
        this.unitSuffix = (unitSuffix != null) ? unitSuffix : "";
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;

        float density = getResources().getDisplayMetrics().density;
        float padTop = 26f * density;
        float padBottom = 28f * density;
        float padHorizontal = 42f * density;

        float chartTop = padTop;
        float chartBottom = height - padBottom;
        float chartHeight = Math.max(1f, chartBottom - chartTop);

        // Líneas guía horizontales
        canvas.drawLine(padHorizontal / 2f, chartTop, width - padHorizontal / 2f, chartTop, gridPaint);
        canvas.drawLine(padHorizontal / 2f, (chartTop + chartBottom) / 2f, width - padHorizontal / 2f, (chartTop + chartBottom) / 2f, gridPaint);
        canvas.drawLine(padHorizontal / 2f, chartBottom, width - padHorizontal / 2f, chartBottom, gridPaint);

        double maxVal = Math.max(currValue, hasPrevious ? prevValue : 0.0);
        if (maxVal <= 0.0) maxVal = 1.0;

        int accentColor;
        if (!hasPrevious) {
            accentColor = ContextCompat.getColor(getContext(), R.color.pastel_blue);
        } else if (currValue >= prevValue) {
            accentColor = ContextCompat.getColor(getContext(), R.color.positive_gain);
        } else {
            accentColor = ContextCompat.getColor(getContext(), R.color.negative_drop);
        }

        linePaint.setColor(accentColor);
        dotCurrPaint.setColor(accentColor);
        fillPaint.setColor((accentColor & 0x00FFFFFF) | 0x26000000); // Mismo color con transparencia

        float dotRadius = 5.5f * density;

        if (!hasPrevious) {
            float cx = width / 2f;
            float cy = chartBottom - (float) ((currValue / maxVal) * chartHeight * 0.85);
            canvas.drawCircle(cx, cy, dotRadius, dotCurrPaint);
            canvas.drawText(String.format(Locale.US, "%.1f %s", currValue, unitSuffix), cx, cy - 10f * density, textValuePaint);
            canvas.drawText(currLabel, cx, height - 8f * density, textLabelPaint);
            return;
        }

        float x1 = padHorizontal;
        float x2 = width - padHorizontal;

        // Escala proporcional con un pequeño margen superior
        float y1 = chartBottom - (float) ((prevValue / maxVal) * chartHeight * 0.85);
        float y2 = chartBottom - (float) ((currValue / maxVal) * chartHeight * 0.85);

        // Área sombreada bajo la línea
        Path areaPath = new Path();
        areaPath.moveTo(x1, chartBottom);
        areaPath.lineTo(x1, y1);
        areaPath.lineTo(x2, y2);
        areaPath.lineTo(x2, chartBottom);
        areaPath.close();
        canvas.drawPath(areaPath, fillPaint);

        // Línea de progreso
        canvas.drawLine(x1, y1, x2, y2, linePaint);

        // Puntos
        canvas.drawCircle(x1, y1, dotRadius, dotPrevPaint);
        canvas.drawCircle(x2, y2, dotRadius, dotCurrPaint);

        // Valores arriba de cada punto
        canvas.drawText(String.format(Locale.US, "%.1f %s", prevValue, unitSuffix), x1, y1 - 10f * density, textValuePaint);
        canvas.drawText(String.format(Locale.US, "%.1f %s", currValue, unitSuffix), x2, y2 - 10f * density, textValuePaint);

        // Etiquetas de fecha/sesión abajo
        canvas.drawText(prevLabel, x1, height - 8f * density, textLabelPaint);
        canvas.drawText(currLabel, x2, height - 8f * density, textLabelPaint);
    }
}