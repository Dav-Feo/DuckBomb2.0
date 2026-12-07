
package it.stark.duckbomb;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

public class SplashActivity extends AppCompatActivity {

    private ProgressBar progressLoading;
    private TextView txtPercentage;
    private TextView txtLoading;
    private ValueAnimator animator;

    private final Handler handler =
            new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_splash);

        enableFullscreen();

        progressLoading = findViewById(R.id.progressLoading);
        txtPercentage = findViewById(R.id.txtPercentage);
        txtLoading = findViewById(R.id.txtLoading);

        View brandContainer = findViewById(R.id.brandContainer);

        // Comparsa graduale del logo
        brandContainer.setAlpha(0f);

        brandContainer.animate()
                .alpha(1f)
                .setDuration(1000)
                .start();

        startLoadingAnimation();
    }

    private void startLoadingAnimation() {

        animator = ValueAnimator.ofInt(0, 100);

        animator.setDuration(2200);
        animator.setInterpolator(new LinearInterpolator());

        animator.addUpdateListener(animation -> {

            int progress = (int) animation.getAnimatedValue();

            progressLoading.setProgress(progress);
            txtPercentage.setText(progress + "%");

            if (progress == 100) {
                txtLoading.setText("SYSTEM READY");
            }
        });

        animator.start();

        handler.postDelayed(() -> {

            Intent intent = new Intent(
                    SplashActivity.this,
                    MainActivity.class
            );

            startActivity(intent);

            overridePendingTransition(
                    android.R.anim.fade_in,
                    android.R.anim.fade_out
            );

            finish();

        }, 2500);
    }

    private void enableFullscreen() {

        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        );
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        if (hasFocus) {
            enableFullscreen();
        }
    }

    @Override
    protected void onDestroy() {

        handler.removeCallbacksAndMessages(null);

        if (animator != null) {
            animator.cancel();
        }

        super.onDestroy();
    }
}
