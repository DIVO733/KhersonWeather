package ua.kherson.weather;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.widget.*;

import org.json.*;

import java.util.*;

public class WeatherCharts extends View {

    static final String[] KEYS = {
        "actual",
        "ECMWF",
        "ICON",
        "GFS",
        "GEM",
        "UKMO"
    };

    static final String[] LABELS = {
        "Фактическая",
        "ECMWF",
        "ICON",
        "GFS",
        "GEM",
        "UKMO"
    };

    static final int[] COLORS = {
        0xffffffff,
        0xff75e0a5,
        0xff82caff,
        0xffff7777,
        0xffffb454,
        0xffc59aff
    };

    private final Paint paint =
        new Paint(Paint.ANTI_ALIAS_FLAG);

    private JSONArray data;

    private final boolean[] visible = {
        true, true, true,
        true, true, true
    };

    public WeatherCharts(Context context) {

        super(context);

        data = WeatherAccuracy.chartData(context);

        setBackgroundColor(0xff1c2b3a);
    }

    public void reload() {

        data = WeatherAccuracy.chartData(
            getContext());

        invalidate();
    }

    public void setSeriesVisible(
        int index, boolean value) {

        if (index >= 0
            && index < visible.length) {

            visible[index] = value;

            invalidate();
        }
    }

    int dp(float value) {

        return Math.round(value *
            getResources()
                .getDisplayMetrics().density);
    }

    @Override
    protected void onDraw(Canvas canvas) {

        super.onDraw(canvas);

        if (data == null || data.length() < 2) {

            paint.setColor(0xffaabed0);
            paint.setTextSize(dp(14));
            paint.setTextAlign(Paint.Align.CENTER);

            canvas.drawText(
                "Недостаточно измерений",
                getWidth() / 2f,
                getHeight() / 2f,
                paint);

            paint.setTextAlign(Paint.Align.LEFT);

            return;
        }

        double min = Double.POSITIVE_INFINITY;

        double max = Double.NEGATIVE_INFINITY;

        long first = Long.MAX_VALUE;

        long last = Long.MIN_VALUE;

        for (int i = 0; i < data.length(); i++) {

            JSONObject row = data.optJSONObject(i);

            if (row == null) continue;

            long time = row.optLong("time");

            first = Math.min(first, time);
            last = Math.max(last, time);

            for (int j = 0; j < KEYS.length; j++) {

                if (!visible[j]) continue;

                double value =
                    row.optDouble(KEYS[j]);

                if (!Double.isFinite(value))
                    continue;

                min = Math.min(min, value);
                max = Math.max(max, value);
            }
        }

        if (!Double.isFinite(min)
            || !Double.isFinite(max)
            || last <= first)
            return;

        min = Math.floor(min - 1);
        max = Math.ceil(max + 1);

        if (max - min < 4) {

            double middle = (min + max) / 2;

            min = middle - 2;
            max = middle + 2;
        }

        float left = dp(44);

        float right = getWidth() - dp(14);

        float top = dp(20);

        float bottom = getHeight() - dp(34);

        if (right <= left || bottom <= top)
            return;

        paint.setTextSize(dp(11));

        paint.setStrokeWidth(dp(1));

        paint.setTextAlign(Paint.Align.LEFT);

        for (int i = 0; i <= 5; i++) {

            float y = top
                + (bottom - top) * i / 5f;

            double value =
                max - (max - min) * i / 5.0;

            paint.setColor(0xff344658);

            canvas.drawLine(
                left, y, right, y, paint);

            paint.setColor(0xffaabed0);

            canvas.drawText(
                String.format(
                    Locale.ROOT,
                    "%.1f°", value),
                dp(2),
                y + dp(4),
                paint);
        }

        if (min < 0 && max > 0) {

            float zero = bottom -
                (float)((0 - min) / (max - min))
                * (bottom - top);

            paint.setColor(0xff708090);

            paint.setStrokeWidth(dp(1));

            canvas.drawLine(
                left, zero, right, zero, paint);
        }

        for (int i = 0; i <= 4; i++) {

            float x = left
                + (right - left) * i / 4f;

            long time = first
                + (last - first) * i / 4;

            paint.setColor(0xff344658);

            canvas.drawLine(
                x, top, x, bottom, paint);

            paint.setColor(0xffaabed0);

            String label =
                MainActivity.date(time, "dd.MM");

            float width =
                paint.measureText(label);

            canvas.drawText(
                label,
                Math.max(0,
                    Math.min(x - width / 2,
                        getWidth() - width)),
                bottom + dp(20),
                paint);
        }

        canvas.save();

        canvas.clipRect(
            left - dp(4),
            top - dp(4),
            right + dp(4),
            bottom + dp(4));

        // Фактическая температура
        // рисуется последней, поверх прогнозов.

        for (int s = KEYS.length - 1;
            s >= 0; s--) {

            if (!visible[s]) continue;

            paint.setColor(COLORS[s]);

            paint.setStrokeWidth(
                s == 0 ? dp(3) : dp(2));

            paint.setStrokeCap(Paint.Cap.ROUND);

            boolean hasPrevious = false;

            float previousX = 0;

            float previousY = 0;

            long previousTime = 0;

            for (int i = 0;
                i < data.length(); i++) {

                JSONObject row =
                    data.optJSONObject(i);

                if (row == null) {

                    hasPrevious = false;

                    continue;
                }

                double value =
                    row.optDouble(KEYS[s]);

                if (!Double.isFinite(value)) {

                    hasPrevious = false;

                    continue;
                }

                long time =
                    row.optLong("time");

                float x = left +
                    (float)((double)(time - first)
                    / (last - first))
                    * (right - left);

                float y = bottom -
                    (float)((value - min)
                    / (max - min))
                    * (bottom - top);

                if (hasPrevious
                    && time - previousTime
                        <= 6L * 3600000L) {

                    canvas.drawLine(
                        previousX,
                        previousY,
                        x, y, paint);
                }

                canvas.drawCircle(
                    x, y,
                    s == 0 ? dp(3) : dp(2),
                    paint);

                previousX = x;

                previousY = y;

                previousTime = time;

                hasPrevious = true;
            }
        }

        canvas.restore();
    }

    public static void addTo(
        Context context,
        LinearLayout parent) {

        TextView title = new TextView(context);

        title.setText(
            "Сравнение температуры за 10 суток");

        title.setTextColor(0xff82caff);

        title.setTextSize(17);

        title.setTypeface(null, Typeface.BOLD);

        parent.addView(title);

        TextView subtitle =
            new TextView(context);

        subtitle.setText(
            "Фактические измерения и прогнозы "
            + "на 24–27 часов вперёд");

        subtitle.setTextColor(0xffaabed0);

        subtitle.setTextSize(12);

        parent.addView(subtitle);

        WeatherCharts chart =
            new WeatherCharts(context);

        int height = Math.round(260 *
            context.getResources()
                .getDisplayMetrics().density);

        parent.addView(chart,
            new LinearLayout.LayoutParams(
                -1, height));

        TextView hint = new TextView(context);

        hint.setText(
            "Нажми на название модели, "
            + "чтобы скрыть или показать её линию.");

        hint.setTextColor(0xffaabed0);

        hint.setTextSize(12);

        parent.addView(hint);

        for (int row = 0; row < 3; row++) {

            LinearLayout line =
                new LinearLayout(context);

            line.setOrientation(
                LinearLayout.HORIZONTAL);

            for (int col = 0; col < 2; col++) {

                final int index = row * 2 + col;

                CheckBox check =
                    new CheckBox(context);

                check.setText(LABELS[index]);

                check.setTextSize(13);

                check.setTextColor(COLORS[index]);

                check.setChecked(true);

                check.setButtonTintList(
                    android.content.res.ColorStateList
                        .valueOf(COLORS[index]));

                check.setOnCheckedChangeListener(
                    (button, checked) -> {

                        chart.setSeriesVisible(
                            index, checked);
                    });

                line.addView(check,
                    new LinearLayout.LayoutParams(
                        0, -2, 1f));
            }

            parent.addView(line);
        }
    }

    public static void addRanking(
        Context context,
        LinearLayout parent) {

        ArrayList<WeatherAccuracy.Score> scores =
            WeatherAccuracy.ranking(context);

        TextView title = new TextView(context);

        title.setText("Рейтинг точности");

        title.setTextSize(19);

        title.setTextColor(0xff82caff);

        title.setTypeface(null, Typeface.BOLD);

        parent.addView(title);

        double maxError = 0;

        for (WeatherAccuracy.Score s : scores) {

            if (Double.isFinite(s.mae)) {

                maxError = Math.max(
                    maxError, s.mae);
            }
        }

        int place = 0;

        for (WeatherAccuracy.Score s : scores) {

            TextView name =
                new TextView(context);

            name.setTextSize(16);

            name.setTextColor(Color.WHITE);

            name.setTypeface(null, Typeface.BOLD);

            if (s.count == 0) {

                name.setText(
                    s.name + " — нет данных");

                parent.addView(name);

                continue;
            }

            place++;

            String medal =
                place == 1 ? "🥇 " :
                place == 2 ? "🥈 " :
                place == 3 ? "🥉 " :
                place + ". ";

            name.setText(
                medal + s.name + "    "
                + String.format(
                    Locale.ROOT,
                    "%.2f°C", s.mae));

            parent.addView(name);

            ProgressBar bar = new ProgressBar(
                context, null,
                android.R.attr.progressBarStyleHorizontal);

            bar.setMax(1000);

            int progress = maxError > 0
                ? (int)Math.round(
                    s.mae / maxError * 1000)
                : 0;

            bar.setProgress(progress);

            bar.setProgressTintList(
                android.content.res.ColorStateList
                    .valueOf(
                        place == 1
                        ? 0xff75e0a5
                        : 0xff82caff));

            parent.addView(bar,
                new LinearLayout.LayoutParams(
                    -1, 18));

            TextView details =
                new TextView(context);

            details.setTextSize(12);

            details.setTextColor(0xffaabed0);

            details.setText(
                "Измерений: " + s.count
                + " · Дней: " + s.days
                + "\nRMSE: "
                + String.format(
                    Locale.ROOT,
                    "%.2f°C", s.rmse)
                + " · Смещение: "
                + String.format(
                    Locale.ROOT,
                    "%+.2f°C", s.bias));

            details.setPadding(0, 4, 0, 12);

            parent.addView(details);
        }

        TextView winner = new TextView(context);

        String best =
            WeatherAccuracy.bestModel(context);

        winner.setTextSize(15);

        winner.setTextColor(0xff75e0a5);

        if ("auto".equals(best)) {

            winner.setText(
                "Недостаточно данных для "
                + "автоматического выбора модели");

        } else {

            winner.setText(
                "Лучшая модель: " + best);
        }

        parent.addView(winner);

        TextView info = new TextView(context);

        info.setText(
            "Чем меньше средняя погрешность, "
            + "тем точнее прогноз.");

        info.setTextSize(12);

        info.setTextColor(0xffaabed0);

        parent.addView(info);
    }
}
