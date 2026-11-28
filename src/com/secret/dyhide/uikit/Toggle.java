package com.secret.dyhide.uikit;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * iOS 风格开关（51×31dp，圆点 27dp），自绘 + 插值动画。
 * 不用 android.widget.Switch：宿主主题一改，原生开关就跑偏了。
 */
public class Toggle extends View {

    public interface OnChange {
        void onChange(Toggle t, boolean checked);
    }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Palette p;
    private boolean checked;
    private float pos;         // 0 = off, 1 = on
    private ValueAnimator anim;
    private OnChange cb;

    public Toggle(Context c, Palette palette) {
        super(c);
        p = palette;
        knob.setColor(0xFFFFFFFF);
        shadow.setColor(0x2A000000);
        setClickable(true);
        setFocusable(true);
        setSoundEffectsEnabled(false);
        setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                setChecked(!checked, true);
                if (cb != null) cb.onChange(Toggle.this, checked);
            }
        });
    }

    public void setOnChange(OnChange c) { cb = c; }

    public boolean isChecked() { return checked; }

    public void setChecked(boolean v) { setChecked(v, false); }

    public void setChecked(boolean v, boolean animate) {
        if (checked == v && (anim == null || !anim.isRunning())) {
            checked = v;
            pos = v ? 1f : 0f;
            invalidate();
            return;
        }
        checked = v;
        if (!animate) {
            pos = v ? 1f : 0f;
            invalidate();
            return;
        }
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(pos, v ? 1f : 0f);
        anim.setDuration(210);
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                pos = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.start();
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(Ui.dp(getContext(), 51), Ui.dp(getContext(), 31));
    }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        float r = h / 2f;
        // 轨道颜色
        int off = p.swOff, on = p.green;
        int col = blend(off, on, pos);
        rect.set(0, 0, w, h);
        track.setColor(col);
        cv.drawRoundRect(rect, r, r, track);
        // 圆点
        float kr = (h - 4) / 2f;
        float cx = kr + 2 + pos * (w - 2 * (kr + 2));
        float cy = h / 2f;
        cv.drawCircle(cx, cy + 0.8f, kr, shadow);
        knob.setColor(p.swKnob);
        cv.drawCircle(cx, cy, kr, knob);
    }

    private static int blend(int a, int b, float t) {
        if (t <= 0f) return a;
        if (t >= 1f) return b;
        int aa = (a >>> 24) & 0xFF, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int ca = (int) (aa + (ba - aa) * t);
        int cr = (int) (ar + (br - ar) * t);
        int cg = (int) (ag + (bg - ag) * t);
        int cb = (int) (ab + (bb - ab) * t);
        return (ca << 24) | (cr << 16) | (cg << 8) | cb;
    }
}
