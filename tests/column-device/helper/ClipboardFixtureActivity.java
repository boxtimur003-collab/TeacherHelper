package ru.teacher.qafixture.clipboard;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.widget.TextView;

/** Test-only activity for three fixed synthetic Unicode inputs on a disposable emulator. */
public final class ClipboardFixtureActivity extends Activity {
    private TextView status;
    private String phrase;
    private boolean copied;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        int choice=getIntent().getIntExtra("fixture",0);
        final String[] fixtures={"1. Прочитайте текст.    2. Прочитайте фразу.\nНад рекой туман.    Солнце за облаками.\nВыпишите слово.    Определите число.", "1. Прочитайте текст.\nНад рекой туман.\nВыпишите слово.", "Имя    Признак\nДом    предмет\nСиний    цвет"};
        phrase=choice>=1 && choice<=fixtures.length ? fixtures[choice-1] : null;
        status=new TextView(this); status.setTextSize(24);status.setPadding(24,24,24,24);
        status.setText(phrase==null ? "Invalid fixed QA fixture" : "Preparing QA clipboard");setContentView(status);
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if(hasFocus && !copied && phrase!=null){
            ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("Synthetic fixed QA text",phrase));
            copied=true;status.setText("QA clipboard ready: "+phrase);
        }
    }
}
