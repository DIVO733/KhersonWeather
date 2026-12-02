package ua.kherson.weather;

import android.content.Context;
import androidx.work.*;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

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

        Context context = getApplicationContext();

        synchronized (LOCK) {

            try {

                if (isStopped())
                    return Result.retry();

                boolean manual = getInputData()
                    .getBoolean("manual", false);

                long updated = MainActivity
                    .cache(context)
                    .getLong("updated", 0);

                long now = System.currentTimeMillis();

                if (manual || now - updated >= INTERVAL) {

                    JSONObject data =
                        MainActivity.fetch();

                    MainActivity.save(context, data);
                }

                long modelsUpdated = MainActivity
                    .cache(context)
                    .getLong("models_updated", 0);

                if (manual ||
                    now - modelsUpdated >= INTERVAL) {

                    if (!isStopped()) {

                        MainActivity.fetchModels(context);
                    }
                }

                WeatherWidget.updateAll(context);

                return Result.success();

            } catch (Exception e) {

                WeatherWidget.updateAll(context);

                if (getRunAttemptCount() >= 5) {

                    return Result.failure();
                }

                return Result.retry();
            }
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

                3, TimeUnit.HOURS,

                15, TimeUnit.MINUTES)

            .setConstraints(constraints())

            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30, TimeUnit.SECONDS)

            .addTag("weather_auto")

            .build();

        WorkManager.getInstance(context)

            .enqueueUniquePeriodicWork(

                PERIODIC,

                ExistingPeriodicWorkPolicy.KEEP,

                request);
    }

    public static void refreshNow(Context context) {

        Data input = new Data.Builder()

            .putBoolean("manual", true)

            .build();

        OneTimeWorkRequest request =
            new OneTimeWorkRequest.Builder(

                WeatherWorker.class)

            .setInputData(input)

            .setConstraints(constraints())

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
