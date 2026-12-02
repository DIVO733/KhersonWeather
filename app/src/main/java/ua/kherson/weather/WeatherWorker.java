package ua.kherson.weather;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.work.*;

import java.util.concurrent.TimeUnit;

import org.json.JSONObject;
import org.json.JSONArray;

public class WeatherWorker extends Worker {

    private static final String PERIODIC =
        "weather_periodic_v2";

    private static final String MANUAL =
        "weather_manual_v2";

    private static final long INTERVAL =
        3L * 60L * 60L * 1000L;

    private static final Object LOCK =
        new Object();

    public WeatherWorker(
        Context context,
        WorkerParameters params) {

        super(context, params);
    }

    @Override
    public Result doWork() {

        Context context =
            getApplicationContext();

        synchronized (LOCK) {

            boolean forecastError = false;

            SharedPreferences prefs =
                MainActivity.cache(context);

            boolean manual = getInputData()
                .getBoolean("manual", false);

            long now =
                System.currentTimeMillis();

            long updated =
                prefs.getLong("updated", 0);

            long modelsUpdated =
                prefs.getLong("models_updated", 0);

            // 1. Основной прогноз погоды.

            if (manual ||
                now - updated >= INTERVAL) {

                try {

                    JSONObject data =
                        MainActivity.fetch();

                    MainActivity.save(
                        context, data);

                } catch (Exception e) {

                    forecastError = true;
                }
            }

            if (isStopped())
                return Result.retry();

            // 2. Загрузка пяти погодных моделей.

            if (manual ||
                now - modelsUpdated >= INTERVAL) {

                try {

                    MainActivity.fetchModels(
                        context);

                    String raw =
                        prefs.getString(
                            "models", "[]");

                    JSONArray models =
                        new JSONArray(raw);

                    // Сохраняем прогнозы
                    // для будущего сравнения.

                    WeatherAccuracy.saveForecasts(
                        context, models);

                } catch (Exception e) {

                    forecastError = true;
                }
            }

            if (isStopped())
                return Result.retry();

            // 3. Фактические метеонаблюдения.

            try {

                WeatherObservations.fetch(
                    context);

            } catch (Exception ignored) {}

            // 4. Определяем лучшую модель.

            try {

                String best =
                    WeatherAccuracy.bestModel(
                        context);

                String selected =
                    WeatherAccuracy.selectedModel(
                        context);

                prefs.edit()

                    .putString(
                        "best_model", best)

                    .putString(
                        "active_model", selected)

                    .putLong(
                        "accuracy_updated",
                        System.currentTimeMillis())

                    .apply();

            } catch (Exception ignored) {}

            // 5. Обновляем виджет.

            WeatherWidget.updateAll(context);

            // 6. Повторная попытка
            // при ошибке загрузки прогноза.

            if (forecastError) {

                if (getRunAttemptCount() >= 5)
                    return Result.failure();

                return Result.retry();
            }

            return Result.success();
        }
    }

    private static Constraints constraints() {

        return new Constraints.Builder()

            .setRequiredNetworkType(
                NetworkType.CONNECTED)

            .build();
    }

    public static void schedule(Context context) {

        PeriodicWorkRequest request =
            new PeriodicWorkRequest.Builder(

                WeatherWorker.class,

                3, TimeUnit.HOURS)

            .setConstraints(
                constraints())

            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30, TimeUnit.SECONDS)

            .addTag("weather_auto")

            .build();

        WorkManager.getInstance(context)

            .enqueueUniquePeriodicWork(

                PERIODIC,

                ExistingPeriodicWorkPolicy.UPDATE,

                request);
    }

    public static void refreshNow(
        Context context) {

        Data input = new Data.Builder()

            .putBoolean("manual", true)

            .build();

        OneTimeWorkRequest request =
            new OneTimeWorkRequest.Builder(

                WeatherWorker.class)

            .setInputData(input)

            .setConstraints(
                constraints())

            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30, TimeUnit.SECONDS)

            .addTag("weather_manual")

            .build();

        WorkManager.getInstance(context)

            .enqueueUniqueWork(

                MANUAL,

                ExistingWorkPolicy.KEEP,

                request);
    }
}
