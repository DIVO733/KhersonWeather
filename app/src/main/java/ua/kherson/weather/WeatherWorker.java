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

    public WeatherWorker(
        Context context,
        WorkerParameters params) {

        super(context, params);
    }

    @Override
    public Result doWork() {

        try {
            Context context = getApplicationContext();

            JSONObject data = MainActivity.fetch();

            MainActivity.save(context, data);

            return Result.success();

        } catch (Exception e) {

            return Result.retry();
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

            .build();

        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                request);
    }

    public static void refreshNow(Context context) {

        OneTimeWorkRequest request =
            new OneTimeWorkRequest.Builder(
                WeatherWorker.class)

            .setConstraints(constraints())

            .setExpedited(
                OutOfQuotaPolicy
                    .RUN_AS_NON_EXPEDITED_WORK_REQUEST)

            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30, TimeUnit.SECONDS)

            .build();

        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                MANUAL,
                ExistingWorkPolicy.KEEP,
                request);
    }
}
