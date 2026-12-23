package com.arcreactor.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Chat with OpenJarvis. "Decode" mode explains messages and social situations; "Talk" is open chat. */
public class AskJarvisActivity extends Activity {

    private final List<String[]> history = new ArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private LinearLayout convo;
    private EditText input;
    private TextView send, modeDecode, modeTalk, hint;
    private boolean decode = true;
    private boolean busy;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout col = Ui.screen(this, "Ask Jarvis");

        LinearLayout modes = new LinearLayout(this);
        modeDecode = Ui.button(this, "DECODE", v -> setMode(true));
        modeTalk = Ui.button(this, "TALK", v -> setMode(false));
        modes.addView(modeDecode, Ui.weighted(this, 4));
        modes.addView(modeTalk, Ui.weighted(this, 4));
        col.addView(modes);

        hint = Ui.text(this, "", 14);
        hint.setTextColor(Ui.DIM);
        hint.setPadding(0, Ui.dp(this, 10), 0, 0);
        col.addView(hint);

        convo = new LinearLayout(this);
        convo.setOrientation(LinearLayout.VERTICAL);
        col.addView(convo, Ui.fullWidth(this, 6));

        input = Ui.input(this, "", true);
        col.addView(input, Ui.fullWidth(this, 14));

        LinearLayout row = new LinearLayout(this);
        send = Ui.button(this, "SEND", v -> send());
        row.addView(send, Ui.weighted(this, 4));
        row.addView(Ui.button(this, "NEW", v -> { history.clear(); convo.removeAllViews(); }), Ui.weighted(this, 4));
        row.addView(Ui.button(this, "SETTINGS", v -> settings()), Ui.weighted(this, 4));
        col.addView(row, Ui.fullWidth(this, 10));

        setMode(true);
    }

    @Override protected void onDestroy() { super.onDestroy(); worker.shutdownNow(); }

    private void setMode(boolean d) {
        if (d != decode && !history.isEmpty()) { history.clear(); convo.removeAllViews(); }
        decode = d;
        modeDecode.setAlpha(d ? 1f : 0.45f);
        modeTalk.setAlpha(d ? 0.45f : 1f);
        hint.setText(d
                ? "Paste a message you got, or describe what happened. Jarvis will say what it probably means and suggest replies."
                : "Ask anything: how to start a task, what to say on a call, help planning your day.");
        input.setHint(d ? "e.g. My boss wrote \"We should talk sometime this week.\" What does that mean?" : "Type here");
    }

    private JarvisClient client() {
        SharedPreferences p = Ui.prefs(this);
        return new JarvisClient(p.getString(Ui.KEY_JARVIS_URL, JarvisClient.DEFAULT_URL), p.getString(Ui.KEY_JARVIS_MODEL, ""));
    }

    private void send() {
        String text = input.getText().toString().trim();
        if (text.isEmpty() || busy) return;
        input.setText("");
        history.add(new String[]{"user", text});
        bubble(text, true);
        TextView thinking = bubble("Jarvis is thinking\u2026", false);
        thinking.setTextColor(Ui.DIM);
        setBusy(true);
        JarvisClient c = client();
        String prompt = decode ? JarvisClient.SOCIAL_PROMPT : JarvisClient.CHAT_PROMPT;
        List<String[]> snapshot = new ArrayList<>(history);
        worker.execute(() -> {
            String reply;
            boolean ok;
            try {
                reply = c.send(prompt, snapshot);
                ok = true;
            } catch (Exception e) {
                reply = JarvisClient.errorMessage(e, c.baseUrl());
                ok = false;
            }
            final String r = reply;
            final boolean good = ok;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                thinking.setText(r);
                thinking.setTextColor(good ? Ui.TEXT : Color.rgb(255, 180, 150));
                if (good) history.add(new String[]{"assistant", r});
                else history.remove(history.size() - 1);
                setBusy(false);
                scrollDown();
            });
        });
        scrollDown();
    }

    private void setBusy(boolean b) {
        busy = b;
        send.setAlpha(b ? 0.4f : 1f);
        send.setText(b ? "WAIT\u2026" : "SEND");
    }

    private TextView bubble(String s, boolean mine) {
        TextView t = Ui.text(this, s, 16);
        t.setTextIsSelectable(true); // so replies can be copied
        int p = Ui.dp(this, 12);
        t.setPadding(p, p, p, p);
        t.setBackground(Ui.outline(this, mine ? Color.argb(25, 255, 255, 255) : Ui.PANEL,
                mine ? Color.argb(60, 255, 255, 255) : Color.argb(140, 79, 227, 255), 14));
        LinearLayout.LayoutParams lp = Ui.fullWidth(this, 10);
        if (mine) { lp.leftMargin = Ui.dp(this, 40); t.setGravity(Gravity.END); }
        else lp.rightMargin = Ui.dp(this, 20);
        convo.addView(t, lp);
        return t;
    }

    private void scrollDown() {
        View root = findViewById(android.R.id.content);
        if (root instanceof android.view.ViewGroup && ((android.view.ViewGroup) root).getChildAt(0) instanceof ScrollView) {
            ScrollView sv = (ScrollView) ((android.view.ViewGroup) root).getChildAt(0);
            sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
        }
    }

    private void settings() {
        SharedPreferences p = Ui.prefs(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        form.setPadding(pad, pad, pad, 0);
        TextView help = Ui.text(this, "Where OpenJarvis is running.\n\n"
                + "\u2022 On this phone (Termux): http://127.0.0.1:8000\n"
                + "\u2022 On a PC on your Wi-Fi: http://<PC address>:8000 (start it with jarvis serve --host 0.0.0.0)\n\n"
                + "Model can stay blank to use OpenJarvis's default.", 14);
        form.addView(help);
        EditText url = Ui.input(this, JarvisClient.DEFAULT_URL, false);
        url.setText(p.getString(Ui.KEY_JARVIS_URL, JarvisClient.DEFAULT_URL));
        form.addView(url, Ui.fullWidth(this, 12));
        EditText model = Ui.input(this, "Model (optional), e.g. qwen3:1.7b", false);
        model.setText(p.getString(Ui.KEY_JARVIS_MODEL, ""));
        form.addView(model, Ui.fullWidth(this, 10));
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Jarvis settings")
                .setView(form)
                .setPositiveButton("Save", (d, w) -> p.edit()
                        .putString(Ui.KEY_JARVIS_URL, JarvisClient.normaliseUrl(url.getText().toString()))
                        .putString(Ui.KEY_JARVIS_MODEL, model.getText().toString().trim())
                        .apply())
                .setNegativeButton("Cancel", null)
                .show();
    }
}
