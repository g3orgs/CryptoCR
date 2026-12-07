package org.cryptoqr.android;

import org.cryptoqr.core.PageEstimator;
import org.cryptoqr.core.PrintGrid;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Scaled A4 layout, available before the user enters a password. */
final class PrintPreview extends LinearLayout {
    private final AppTheme theme;
    private final Sheet thumbnail;
    private final TextView summary;
    private final TextView size;
    private PrintGrid grid;
    private PageEstimator.Plan plan;

    PrintPreview(Context context) {
        super(context);
        theme = AppTheme.current(context);
        setPadding(dp(10), dp(6), dp(12), dp(6));
        setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable background = new GradientDrawable();
        background.setColor(theme.lavender);
        background.setCornerRadius(dp(14));
        setBackground(background);

        thumbnail = new Sheet(context);
        thumbnail.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(thumbnail, new LayoutParams(dp(80), dp(104)));
        LinearLayout captions = new LinearLayout(context);
        captions.setPadding(dp(8), 0, 0, 0);
        captions.setOrientation(VERTICAL);
        TextView heading = caption(context.getString(R.string.preview_heading), 16, theme.accent);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        captions.addView(heading);
        summary = caption("", 13, theme.text);
        captions.addView(summary);
        size = caption("", 12, theme.muted);
        captions.addView(size);
        addView(captions, new LayoutParams(0, -2, 1));
        setFocusable(true);
        setOnClickListener(v -> openPreview());
    }

    void showLayout(PrintGrid grid, PageEstimator.Plan plan, String error) {
        this.grid = grid;
        this.plan = plan;
        thumbnail.setPage(grid, plan, 0);
        Context context = getContext();
        String counts = plan == null ? context.getString(R.string.preview_empty)
                : context.getString(R.string.preview_counts, plan.dataCodes, plan.reserveCodes,
                        plan.totalCodes, plan.pages);
        summary.setText(error == null ? counts : counts + "\n" + error);
        String edge = context.getString(R.string.preview_edge, grid.millimeters());
        size.setText(grid == PrintGrid.FOUR_BY_FOUR ? context.getString(R.string.preview_dense, edge) : edge);
        setContentDescription(context.getString(R.string.preview_description, grid,
                summary.getText(), size.getText()));
    }

    private void openPreview() {
        if (grid == null) return;
        Context context = getContext();
        Sheet enlarged = new Sheet(context);
        enlarged.setPage(grid, plan, 0);
        int total = plan == null ? 1 : plan.pages;
        LinearLayout body = new LinearLayout(context);
        body.setPadding(dp(12), dp(8), dp(12), 0);
        body.setOrientation(VERTICAL);
        // Keep the footer accessible even if the dialog has less room in landscape.
        int maxHeight = Math.min(dp(520),
                getResources().getDisplayMetrics().heightPixels / 2);
        body.addView(enlarged, new LayoutParams(-1, maxHeight, 1));
        TextView status = caption("", 14, theme.text);
        status.setGravity(Gravity.CENTER);
        if (total > 1) {
            LinearLayout paging = new LinearLayout(context);
            paging.setGravity(Gravity.CENTER_VERTICAL);
            Button previous = pageButton("‹", context.getString(R.string.previous_page));
            Button next = pageButton("›", context.getString(R.string.next_page));
            paging.addView(previous, new LayoutParams(dp(54), dp(48)));
            paging.addView(status, new LayoutParams(0, -2, 1));
            paging.addView(next, new LayoutParams(dp(54), dp(48)));
            body.addView(paging);
            Runnable refresh = () -> {
                enlarged.invalidate();
                status.setText(context.getString(R.string.page_number, enlarged.page + 1, total));
                previous.setEnabled(enlarged.page > 0);
                next.setEnabled(enlarged.page + 1 < total);
            };
            previous.setOnClickListener(v -> { enlarged.page--; refresh.run(); });
            next.setOnClickListener(v -> { enlarged.page++; refresh.run(); });
            refresh.run();
        } else {
            body.addView(status);
            status.setText(plan == null ? context.getString(R.string.preview_grid, grid) : context.getString(R.string.page_number, 1, 1));
        }
        if (plan != null) {
            TextView legend = caption(context.getString(R.string.preview_legend), 13, theme.muted);
            legend.setGravity(Gravity.CENTER);
            body.addView(legend);
        }
        new AlertDialog.Builder(context).setTitle(context.getString(R.string.preview_title))
                .setView(body).setPositiveButton(context.getString(R.string.close), null).show();
    }

    private Button pageButton(String text, String description) {
        Button button = new Button(getContext());
        button.setText(text);
        button.setTextSize(20);
        button.setContentDescription(description);
        return button;
    }

    private TextView caption(String text, int sp, int color) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static final class Sheet extends View {
        private static final int PLUM = 0xff514490;
        private static final int GRAY = 0xff5d586a;
        private static final int GREEN = 0xff25604f;
        private final String dataMark;
        private final String spareMark;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private PrintGrid grid;
        private PageEstimator.Plan plan;
        private int page;

        Sheet(Context context) {
            super(context);
            dataMark = context.getString(R.string.preview_data_mark);
            spareMark = context.getString(R.string.preview_spare_mark);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setPage(PrintGrid grid, PageEstimator.Plan plan, int page) {
            this.grid = grid;
            this.plan = plan;
            this.page = page;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (grid == null) return;
            float w = PrintGrid.PAGE_WIDTH, h = PrintGrid.PAGE_HEIGHT;
            float scale = Math.min((getWidth() - 4f) / w, (getHeight() - 4f) / h);
            if (scale <= 0) return;
            canvas.save();
            canvas.translate((getWidth() - w * scale) / 2, (getHeight() - h * scale) / 2);
            canvas.scale(scale, scale);
            rect(canvas, -1, -1, w + 1, h + 1, 0xffaaa5b7);
            rect(canvas, 0, 0, w, h, Color.WHITE);
            rect(canvas, 25, 19, 183, 28, GRAY);
            rect(canvas, 25, 40, 267, 44, 0xffbcb9c3);
            rect(canvas, 25, h - 24, 308, h - 20, 0xffbcb9c3);
            for (int slot = 0; slot < grid.capacity; slot++) {
                float x = grid.x(slot), y = grid.y(slot), edge = grid.codeSize;
                int position = page * grid.capacity + slot;
                if (plan == null || position >= plan.totalCodes) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(0xffd9d5e0);
                    paint.setStrokeWidth(1.5f);
                    canvas.drawRect(x, y, x + edge, y + edge, paint);
                    paint.setStyle(Paint.Style.FILL);
                    continue;
                }
                boolean spare = plan.isReserve(position);
                int ink = spare ? GREEN : PLUM;
                rect(canvas, x, y, x + edge, y + edge, spare ? 0xffdbebe5 : 0xffe6e1f3);
                float unit = edge / 8;
                finder(canvas, x + unit / 2, y + unit / 2, unit, ink);
                finder(canvas, x + edge - unit * 2.5f, y + unit / 2, unit, ink);
                finder(canvas, x + unit / 2, y + edge - unit * 2.5f, unit, ink);
                paint.setColor(ink);
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setTextSize(edge * (position < 99 ? 0.26f : 0.19f));
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText((spare ? spareMark : dataMark) + (position + 1), x + edge / 2,
                        y + edge * 0.61f, paint);
            }
            canvas.restore();
        }

        private void finder(Canvas c, float x, float y, float unit, int ink) {
            rect(c, x, y, x + unit * 2, y + unit * 2, ink);
            rect(c, x + unit * 0.4f, y + unit * 0.4f, x + unit * 1.6f, y + unit * 1.6f, Color.WHITE);
            rect(c, x + unit * 0.7f, y + unit * 0.7f, x + unit * 1.3f, y + unit * 1.3f, ink);
        }

        private void rect(Canvas c, float x, float y, float right, float bottom, int color) {
            paint.setColor(color);
            c.drawRect(x, y, right, bottom, paint);
        }
    }
}
