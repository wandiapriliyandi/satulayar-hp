package id.satulayar.hp;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

/** Warna dan pembantu tampilan: gelap futuristik, aksen kuning tile SL. */
final class Ui {

    static final int BG = Color.parseColor("#0B0F14");
    static final int CARD = Color.parseColor("#141C26");
    static final int CARD_STROKE = Color.parseColor("#243140");
    static final int YELLOW = Color.parseColor("#FFD400");
    static final int TEXT = Color.parseColor("#F5F7FA");
    static final int MUTED = Color.parseColor("#9AA7B4");
    static final int GREEN = Color.parseColor("#3DDC84");
    static final int ORANGE = Color.parseColor("#FFAB40");
    static final int RED = Color.parseColor("#FF5252");

    private static final int[] AVATAR_COLORS = {
            Color.parseColor("#FFD400"), Color.parseColor("#25D366"),
            Color.parseColor("#EA4335"), Color.parseColor("#FF0033"),
            Color.parseColor("#E1306C"), Color.parseColor("#00B8D9"),
            Color.parseColor("#7C4DFF"), Color.parseColor("#FF9100"),
            Color.parseColor("#00C853"), Color.parseColor("#2979FF"),
    };

    private Ui() {
    }

    static int dp(Context ctx, int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, ctx.getResources().getDisplayMetrics()));
    }

    static GradientDrawable rounded(int fill, int stroke, float radiusDp, Context ctx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(ctx, Math.round(radiusDp)));
        if (stroke != 0) {
            d.setStroke(Math.max(1, dp(ctx, 1)), stroke);
        }
        return d;
    }

    static GradientDrawable circle(int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        return d;
    }

    static TextView text(Context ctx, String s, float sizeSp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        t.setTextColor(color);
        if (bold) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return t;
    }

    static int avatarColor(String nama) {
        int h = nama == null ? 0 : Math.abs(nama.hashCode());
        return AVATAR_COLORS[h % AVATAR_COLORS.length];
    }

    /** Huruf awal nama layanan, maks 2 huruf (mis. "WhatsApp Web" -> "WW"). */
    static String inisial(String nama) {
        if (nama == null || nama.trim().isEmpty()) {
            return "?";
        }
        String[] kata = nama.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String k : kata) {
            if (!k.isEmpty() && sb.length() < 2) {
                sb.append(Character.toUpperCase(k.charAt(0)));
            }
        }
        return sb.toString();
    }

    static TextView avatar(Context ctx, String nama, int sizeDp) {
        TextView t = text(ctx, inisial(nama), sizeDp * 0.38f, Color.parseColor("#101418"), true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(circle(avatarColor(nama)));
        return t;
    }
}
