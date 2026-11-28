package com.secret.dyhide.uikit;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** iOS 底部抽屉：抓手 + 大标题 + 内容区，滑入滑出。 */
public class Sheet {

    private final Dialog dlg;
    private final Context ctx;
    private final Palette p;
    private final LinearLayout root;
    private final LinearLayout header;
    private final LinearLayout body;
    private final TextView subView;
    private final MaxScroll scroll;
    private Runnable onDismiss;
    private boolean fired;

    public Sheet(Context ctx) {
        this.ctx = ctx;
        this.p = Palette.of(ctx);

        root = Ui.v(ctx);
        root.setBackground(Ui.roundTop(ctx, p.groupBg, 12f));

        // 抓手
        LinearLayout grabWrap = Ui.v(ctx);
        grabWrap.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        grabWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        View grab = new View(ctx);
        grab.setBackground(Ui.round(ctx, p.grabber, 99f));
        LinearLayout.LayoutParams glp = Ui.lp(Ui.dp(ctx, 36), Ui.dp(ctx, 5));
        glp.gravity = Gravity.CENTER_HORIZONTAL;
        grabWrap.addView(grab, glp);
        root.addView(grabWrap);

        // 标题行
        header = Ui.h(ctx);
        Ui.pad(ctx, header, 20, 10, 16, 8);
        LinearLayout col = Ui.v(ctx);
        header.addView(col, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView title = Cell.bigTitle(ctx, p, "dyhide");
        title.setId(android.R.id.title);
        col.addView(title);
        subView = Ui.subtitle(ctx, "", p);
        Ui.margins(subView, 0, Ui.dp(ctx, 3), 0, 0);
        col.addView(subView);
        TextView done = Ui.text(ctx, "完成", 16, p.accent, true);
        Ui.pad(ctx, done, 10, 6, 6, 6);
        done.setClickable(true);
        Ui.ripple(done, p);
        done.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dismiss(); }
        });
        header.addView(done);
        root.addView(header);

        // 内容
        body = Ui.v(ctx);
        Ui.pad(ctx, body, 16, 2, 16, 8);
        scroll = new MaxScroll(ctx);
        scroll.setMaxHeight((int) (ctx.getResources().getDisplayMetrics().heightPixels * 0.72f));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        View bottom = new View(ctx);
        root.addView(bottom, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 10)));

        dlg = new Dialog(ctx);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(root);
        dlg.setCanceledOnTouchOutside(true);
        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) { fireDismiss(); }
        });
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.4f;
            lp.gravity = Gravity.BOTTOM;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            w.setAttributes(lp);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    public Sheet title(String t, String sub) {
        TextView tv = (TextView) header.findViewById(android.R.id.title);
        if (tv != null) tv.setText(t);
        subView.setText(sub == null ? "" : sub);
        return this;
    }

    public void setSubtitle(String sub) {
        subView.setText(sub == null ? "" : sub);
    }

    public LinearLayout body() { return body; }

    public void setOnDismiss(Runnable r) { onDismiss = r; }

    private void fireDismiss() {
        if (fired) return;
        fired = true;
        if (onDismiss != null) {
            Runnable r = onDismiss;
            onDismiss = null;
            try { r.run(); } catch (Throwable t) {
                com.secret.dyhide.bridge.Xp.log("XProHideContacts: sheet onDismiss " + t);
            }
        }
    }

    public Palette palette() { return p; }

    public boolean isShowing() { return dlg.isShowing(); }

    public void show() {
        dlg.show();
        root.post(new Runnable() {
            @Override public void run() {
                root.setTranslationY(root.getHeight());
                root.animate().translationY(0f).setDuration(220)
                        .setInterpolator(new DecelerateInterpolator(1.4f)).start();
            }
        });
    }

    public void dismiss() {
        if (!dlg.isShowing()) return;
        root.animate().translationY(root.getHeight()).setDuration(160)
                .withEndAction(new Runnable() {
                    @Override public void run() { dlg.dismiss(); }
                }).start();
    }

    /** 限高滚动容器：内容少时贴合内容，内容多时不超过上限 */
    static class MaxScroll extends ScrollView {
        private int maxPx = Integer.MAX_VALUE;

        MaxScroll(Context c) { super(c); }

        void setMaxHeight(int px) { maxPx = px; }

        @Override protected void onMeasure(int w, int h) {
            super.onMeasure(w, h);
            int measured = getMeasuredHeight();
            if (measured > maxPx && maxPx > 0) {
                setMeasuredDimension(getMeasuredWidth(), maxPx);
            }
        }
    }
}
