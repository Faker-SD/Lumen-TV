package app.lumen.tv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The code a phone types in to send to this TV (the owner, 2026-12-08), large, for two minutes or till it's in. */
public class PairCode extends Activity {
    private static String shown = "";
    private static PairCode open;

    static void show(Context c, String code) {
        shown = code;
        if (open != null) {
            open.fill();
            return;
        }
        Intent i = new Intent(c, PairCode.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    static void done() {
        if (open != null) open.finish();
    }

    private TextView big;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        open = this;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setBackgroundColor(0xF20E1016);
        TextView head = Ui.text(this, 20, Ui.bold, 0xFFFFFFFF);
        head.setGravity(Gravity.CENTER);
        head.setText(R.string.send_code_title);
        col.addView(head);
        big = Ui.text(this, 72, Ui.heavy, 0xFFFF6A3D);
        big.setGravity(Gravity.CENTER);
        big.setLetterSpacing(0.3f);
        col.addView(big, PlayHub.lp(-2, -2, 0, 18, 0, 18));
        TextView foot = Ui.text(this, 13, Ui.regular, 0xB3FFFFFF);
        foot.setGravity(Gravity.CENTER);
        foot.setText(R.string.send_code_foot);
        col.addView(foot);
        setContentView(col);
        fill();
        col.postDelayed(this::finish, 120_000);
    }

    private void fill() {
        if (big != null) big.setText(shown);
    }

    @Override
    protected void onDestroy() {
        if (open == this) open = null;
        super.onDestroy();
    }
}
