package com.arcreactor.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/** Ready-made phrases to read out, show someone, or have the phone speak. */
public class ScriptsActivity extends Activity {

    private static final int DIALOG_THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert;

    private Store store;
    private List<String> scripts;
    private LinearLayout page;
    private TextToSpeech tts;
    private boolean ttsReady;
    private boolean showingCard;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        scripts = store.loadScripts();
        tts = new TextToSpeech(this, status -> {
            ttsReady = status == TextToSpeech.SUCCESS;
            if (ttsReady) tts.setLanguage(Locale.getDefault());
        });
        page = Ui.page(this);
        setContentView(page);
        showList();
    }

    private void showList() {
        showingCard = false;
        page.removeAllViews();
        page.setGravity(Gravity.NO_GRAVITY);
        page.addView(Ui.title(this, "SCRIPTS"));
        TextView hint = Ui.body(this, "Tap a card to show it big or have it spoken. Long-press to edit.", 14);
        hint.setPadding(0, 0, 0, Ui.dp(this, 12));
        page.addView(hint);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < scripts.size(); i++) {
            final int index = i;
            TextView card = Ui.body(this, scripts.get(i), 20);
            card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
            card.setBackground(Ui.outline(this, 18));
            LinearLayout.LayoutParams lp = Ui.wide();
            lp.bottomMargin = Ui.dp(this, 10);
            card.setOnClickListener(v -> showCard(scripts.get(index)));
            card.setOnLongClickListener(v -> { editDialog(index); return true; });
            list.addView(card, lp);
        }
        scroll.addView(list);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView add = Ui.button(this, "+  NEW CARD");
        add.setOnClickListener(v -> editDialog(-1));
        page.addView(add, Ui.wide());
    }

    private void showCard(String text) {
        showingCard = true;
        page.removeAllViews();
        TextView big = Ui.body(this, text, 38);
        big.setGravity(Gravity.CENTER);
        page.addView(big, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout row = new LinearLayout(this);
        TextView speak = Ui.button(this, "SPEAK");
        speak.setOnClickListener(v -> {
            if (ttsReady) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "script");
            else Toast.makeText(this, "This phone's voice isn't available. Check text-to-speech in Settings.",
                    Toast.LENGTH_LONG).show();
        });
        TextView back = Ui.button(this, "BACK");
        back.setOnClickListener(v -> showList());
        LinearLayout.LayoutParams l = Ui.weighted(1);
        l.setMarginEnd(Ui.dp(this, 12));
        row.addView(speak, l);
        row.addView(back, Ui.weighted(1));
        page.addView(row, Ui.wide());
    }

    private void editDialog(int index) {
        EditText input = new EditText(this);
        input.setHint("What do you want to say?");
        if (index >= 0) input.setText(scripts.get(index));
        int pad = Ui.dp(this, 20);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input, Ui.wide());

        AlertDialog.Builder b = new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(index >= 0 ? "Edit card" : "New card")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String text = input.getText().toString().trim();
                    if (text.isEmpty()) return;
                    if (index >= 0) scripts.set(index, text); else scripts.add(text);
                    store.saveScripts(scripts);
                    showList();
                })
                .setNegativeButton("Cancel", null);
        if (index >= 0) {
            b.setNeutralButton("Delete", (d, w) -> {
                scripts.remove(index);
                store.saveScripts(scripts);
                showList();
            });
        }
        b.show();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (showingCard) showList(); else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        tts.shutdown();
    }
}
