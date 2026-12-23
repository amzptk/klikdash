package com.ashafizullah.klikdash;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static com.ashafizullah.klikdash.HomeActivity.ACTIVE;
import static com.ashafizullah.klikdash.HomeActivity.AMBER;
import static com.ashafizullah.klikdash.HomeActivity.BG;
import static com.ashafizullah.klikdash.HomeActivity.DIM;
import static com.ashafizullah.klikdash.HomeActivity.FAINT;
import static com.ashafizullah.klikdash.HomeActivity.INK;
import static com.ashafizullah.klikdash.HomeActivity.LINE;
import static com.ashafizullah.klikdash.HomeActivity.PANEL;
import static com.ashafizullah.klikdash.HomeActivity.SOFT;
import static com.ashafizullah.klikdash.HomeActivity.TEXT;

/**
 * Dzikir pagi & petang dengan penghitung berpanduan. Data dari assets/dzikir.json, dibangun dari KlikBand
 * (tools/build_dzikir.mjs): urutan & jumlah dari Almanhaj, Latin mengikuti Hisnul Muslim, ayat dari Tanzil Quran Text
 * (Simple Plain, Version 1.1). Judul, arti, dan catatan punya versi English (title_en, meaning_en, note_en) untuk antarmuka English.
 */
public class DzikirActivity extends Activity {

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    /** Kunci internal (JSON, prefs, extra "period", tool AI); teks tampilannya dari resource. */
    static final String PAGI = "pagi", PETANG = "petang";

    static final class Item {
        String title, arabic, latin, meaning, note;
        int count;
        /** Potongan audio satu kali baca, diputar berurutan ({@link DzikirAudio#file}). */
        String[] audio;
    }

    float dp, sp;
    Typeface fHeavy, fBold, fMono, fMonoBold, fArab, fSerif;

    String period;
    final List<Item> items = new ArrayList<>();
    int[] counts = new int[0];
    int cur;

    ListView list;
    ItemAdapter adapter;
    TextView step, arab, latin, meaning, note, title, npSub;
    ScrollView scroll;
    Key cPagi, cPetang, cMode, kPlay, cFull, kPlayFs;
    // Layar penuh bacaan dzikir: teks Arab sebesar yang muat, tombol hilang sendiri tanpa sentuhan.
    LinearLayout fsRoot, fsTop, fsControls;
    SweepTextView fsArab;
    float[] fsCharCum;
    int fsLastPos = -1;
    final Runnable fsTick = new Runnable() {
        @Override public void run() {
            if (!fullScreen) return;
            highlightSweep();
            fsHandler.postDelayed(this, 50);
        }
    };
    boolean fullScreen, fsControlsShown = true;
    final Handler fsHandler = new Handler(Looper.getMainLooper());
    final Runnable fsHide = this::hideFsControls;
    Counter counter;
    /** Bacaan pemutar yang terakhir diikuti tampilan; -1: ikuti lagi (halaman baru tampil). */
    int followed = -1;
    /** Popup unduh disetujui dari tombol PUTAR: begitu audio lengkap, langsung putar. */
    boolean playAfterDownload;
    final Runnable onService = this::refreshPlayer;
    /** Isi dialog Audio dzikir selagi terbuka: diisi ulang saat unduhan selesai (tombol UNDUH ULANG kembali aktif). */
    Runnable audioDialog;
    boolean audioDialogBusy;

    int themeBuilt;

    @Override protected void onResume() {
        super.onResume();
        if (Theme.stale(this, themeBuilt)) return;
        DzikirService.listeners.add(onService);
        followed = -1;
        counts = loadCounts(); // bisa bertambah oleh pemutar selama halaman ini tidak tampil
        show(cur);
        refreshPlayer();
    }

    @Override protected void onPause() {
        DzikirService.listeners.remove(onService);
        super.onPause();
    }

    @Override protected void attachBaseContext(Context base) { super.attachBaseContext(Lang.wrap(base)); }

    @Override protected void onCreate(Bundle b) {
        themeBuilt = Theme.apply(this);
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        sp = getResources().getDisplayMetrics().scaledDensity;
        fHeavy = font("display.ttf", "'opsz' 72, 'wght' 800");
        fBold = font("display.ttf", "'opsz' 36, 'wght' 700");
        fMono = font("mono.ttf", "'wdth' 100, 'wght' 400");
        fMonoBold = font("mono.ttf", "'wdth' 100, 'wght' 700");
        fArab = font("arabic.ttf", null);
        fSerif = font("serif.ttf", null);
        DzikirService.loadMode(this);
        setContentView(buildUi());
        String p = getIntent().getStringExtra("period");
        open(p != null ? p : DzikirService.active ? DzikirService.period : currentPeriod(this));
        if (DzikirAudio.ready(this) && !DzikirAudio.updateAsked) DzikirAudio.checkUpdate(this);
        pruneCounts(this);
    }

    /** Hitungan hari-hari sebelumnya tidak dipakai lagi; tanpa ini file prefs bertambah dua kunci per hari. */
    static void pruneCounts(Context c) {
        SharedPreferences p = DzikirAudio.prefs(c);
        String today = key(PAGI).substring(key(PAGI).lastIndexOf('_'));
        SharedPreferences.Editor e = null;
        for (String k : p.getAll().keySet()) {
            if (k.startsWith("c_") && !k.endsWith(today)) {
                if (e == null) e = p.edit();
                e.remove(k);
            }
        }
        if (e != null) e.apply();
    }

    @Override protected void onNewIntent(android.content.Intent i) {
        super.onNewIntent(i);
        String p = i.getStringExtra("period");
        if (p != null && !p.equals(period)) open(p);
    }

    // ---------------------------------------------------------------- data

    /** Pagi sebelum Ashar, petang sejak Ashar (lokasi dari pengaturan home; tanpa lokasi: Jakarta). */
    static String currentPeriod(android.content.Context c) {
        SharedPreferences hp = Prefs.of(c);
        double lat = -6.2088, lon = 106.8456;
        try {
            String la = hp.getString("lat", null), lo = hp.getString("lon", null);
            if (la != null && lo != null) { lat = Double.parseDouble(la); lon = Double.parseDouble(lo); }
        } catch (NumberFormatException ignored) { }
        Calendar now = Calendar.getInstance();
        int ashar = PrayerTimes.compute(now, lat, lon, PrayerTimes.method(hp))[2];
        int min = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return min < ashar ? PAGI : PETANG;
    }

    void open(String p) {
        period = p;
        items.clear();
        items.addAll(items(this, p));
        counts = loadCounts();
        boolean here = DzikirService.active && p.equals(DzikirService.period);
        cur = here ? Math.min(DzikirService.index, Math.max(0, items.size() - 1)) : firstUndone();
        followed = here ? cur : -1;
        cPagi.setOn(PAGI.equals(p));
        cPetang.setOn(PETANG.equals(p));
        title.setText(PAGI.equals(p) ? R.string.dzikir_title_pagi : R.string.dzikir_title_petang);
        adapter.notifyDataSetChanged();
        show(cur);
        refreshPlayer();
    }

    private static JSONObject data;

    /** assets/dzikir.json, dimuat sekali per proses; dipakai halaman ini, pemutar, dan unduhan audio. */
    static synchronized JSONObject data(Context c) {
        if (data == null) {
            try (InputStream in = c.getAssets().open("dzikir.json")) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                for (int k; (k = in.read(buf)) > 0; ) out.write(buf, 0, k);
                data = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            } catch (Exception e) {
                android.util.Log.w("KlikDash", "Muat dzikir.json gagal", e);
                return new JSONObject();
            }
        }
        return data;
    }

    /** Bacaan dzikir {@code p} dalam bahasa antarmuka. */
    static List<Item> items(Context c, String p) {
        List<Item> list = new ArrayList<>();
        JSONArray arr = data(c).optJSONArray(p);
        String sfx = Lang.en() ? "_en" : "";
        for (int i = 0; arr != null && i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            Item it = new Item();
            it.arabic = o.optString("arabic");
            it.latin = o.optString("latin");
            it.title = pick(o, "title", sfx, it.latin);
            it.meaning = pick(o, "meaning", sfx, "");
            it.note = pick(o, "note", sfx, null);
            it.count = Math.max(1, o.optInt("count", 1));
            JSONArray a = o.optJSONArray("audio");
            it.audio = new String[a != null ? a.length() : 0];
            for (int k = 0; k < it.audio.length; k++) it.audio[k] = a.optString(k);
            if (DzikirAudio.muflih(c)) it.audio = DzikirAudio.muflihClips(it.audio);
            list.add(it);
        }
        return list;
    }

    /** Field dalam bahasa antarmuka (mis. "meaning_en"), atau versi Indonesia bila kosong. */
    static String pick(JSONObject o, String key, String sfx, String fallback) {
        if (!sfx.isEmpty() && !o.isNull(key + sfx)) return o.optString(key + sfx);
        return o.isNull(key) ? fallback : o.optString(key);
    }

    /**
     * Progres disimpan per hari dan per waktu, jadi keluar-masuk tidak mengulang hitungan. Pemutar
     * ({@link DzikirService}) menambah hitungan di tempat yang sama.
     */
    static String key(String period) {
        return "c_" + period + "_" + new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    static int[] loadCounts(Context ctx, String period, int n) {
        int[] c = new int[n];
        String[] f = DzikirAudio.prefs(ctx).getString(key(period), "").split(",");
        for (int i = 0; i < c.length && i < f.length; i++) {
            try { c[i] = Integer.parseInt(f[i]); } catch (NumberFormatException ignored) { }
        }
        return c;
    }

    static void saveCounts(Context ctx, String period, int[] counts) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < counts.length; i++) s.append(i > 0 ? "," : "").append(counts[i]);
        DzikirAudio.prefs(ctx).edit().putString(key(period), s.toString()).apply();
    }

    int[] loadCounts() { return loadCounts(this, period, items.size()); }

    void saveCounts() { saveCounts(this, period, counts); }

    boolean done(int i) { return counts[i] >= items.get(i).count; }

    int firstUndone() {
        for (int i = 0; i < items.size(); i++) if (!done(i)) return i;
        return Math.max(0, items.size() - 1);
    }

    boolean allDone() {
        for (int i = 0; i < items.size(); i++) if (!done(i)) return false;
        return !items.isEmpty();
    }

    // ---------------------------------------------------------------- perilaku

    void show(int i) {
        if (items.isEmpty()) return;
        cur = Math.max(0, Math.min(i, items.size() - 1));
        Item it = items.get(cur);
        step.setText(getString(R.string.dzikir_step, cur + 1, items.size(), it.title.toUpperCase(Lang.locale()), it.count));
        arab.setText(it.arabic);
        latin.setText(it.latin);
        meaning.setText(it.meaning);
        note.setText(it.note != null ? it.note : "");
        note.setVisibility(it.note != null ? View.VISIBLE : View.GONE);
        scroll.scrollTo(0, 0);
        counter.invalidate();
        adapter.notifyDataSetChanged();
        int first = list.getFirstVisiblePosition(), last = list.getLastVisiblePosition();
        if (cur < first || cur > last) list.setSelectionFromTop(cur, px(8));
    }

    /** Ketuk = satu hitungan; begitu jumlahnya terpenuhi, pindah ke bacaan berikutnya yang belum selesai. */
    void count() {
        if (items.isEmpty()) return;
        if (allDone()) { // ulangi dari awal
            counts = new int[items.size()];
            saveCounts();
            show(0);
            return;
        }
        if (done(cur)) { show(firstUndone()); return; }
        counts[cur]++;
        saveCounts();
        counter.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (done(cur)) {
            counter.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            final int next = firstUndone();
            counter.invalidate();
            adapter.notifyDataSetChanged();
            if (!allDone()) counter.postDelayed(() -> show(next), 450); // beri jeda singkat agar angka penuh terlihat
        } else {
            counter.invalidate();
            adapter.notifyDataSetChanged();
        }
    }

    // ---------------------------------------------------------------- audio

    /** Pemutar sedang memegang dzikir yang tampil (pagi/petang yang sama). */
    boolean here() { return DzikirService.active && period.equals(DzikirService.period); }

    boolean playingHere() { return here() && DzikirService.playing; }

    /** PUTAR/JEDA: bacaan yang tampil = bacaan pemutar: jeda/lanjut; selain itu putar bacaan yang tampil. */
    void togglePlay() {
        if (DzikirAudio.downloading) return;
        if (!DzikirAudio.ready(this)) { askDownload(); return; }
        if (here() && DzikirService.index == cur) DzikirService.send(this, DzikirService.ACTION_TOGGLE);
        else DzikirService.play(this, period, cur);
    }

    /** ‹ / ›: saat diputar, pemutar ikut pindah bacaan (tampilan menyusul lewat refreshPlayer). */
    void stepBy(int d) {
        if (playingHere()) DzikirService.send(this, d > 0 ? DzikirService.ACTION_NEXT : DzikirService.ACTION_PREV);
        else show(cur + d);
    }

    /** Saat dzikir diputar, ketuk bacaan di daftar langsung memutarnya; selain itu hanya membuka. */
    void pickItem(int i) {
        if (playingHere()) DzikirService.play(this, period, i);
        show(i);
    }

    void askDownload() {
        SettingsActivity.showDark(new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.dzikir_audio_title)
                .setMessage(R.string.dzikir_audio_desc)
                .setPositiveButton(R.string.dzikir_audio_download, (d, w) -> {
                    playAfterDownload = true;
                    DzikirAudio.download(this, false);
                })
                .setNegativeButton(R.string.quran_not_now, null));
    }

    void askUpdate() {
        DzikirAudio.updateAsked = true;
        SettingsActivity.showDark(new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.dzikir_update_title)
                .setMessage(R.string.dzikir_update_desc)
                .setPositiveButton(R.string.dzikir_audio_download, (d, w) -> DzikirAudio.download(this, false))
                .setNegativeButton(R.string.quran_not_now, null));
    }

    /** Pilihan pemutaran (LANJUT / SATU BACAAN) dan unduh ulang audio. */
    void showAudioDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(24), px(4), px(24), px(8));
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            box.removeAllViews();
            box.addView(caption(getString(R.string.dzikir_after)));
            Key cont = chip(getString(R.string.dzikir_mode_continue), () -> { DzikirService.setSingle(this, false); fill[0].run(); });
            cont.setOn(!DzikirService.single);
            Key one = chip(getString(R.string.dzikir_mode_single), () -> { DzikirService.setSingle(this, true); fill[0].run(); });
            one.setOn(DzikirService.single);
            box.addView(chipRow(cont, one));
            box.addView(hint(getString(DzikirService.single ? R.string.dzikir_hint_single : R.string.dzikir_hint_continue)));
            box.addView(caption(getString(R.string.dzikir_source_caption)));
            Key bawaan = chip(getString(R.string.dzikir_source_bawaan), () -> {
                DzikirAudio.setSource(this, false);
                if (!DzikirAudio.ready(this)) DzikirAudio.download(this, false);
                fill[0].run(); refreshPlayer();
            });
            bawaan.setOn(!DzikirAudio.muflih(this));
            Key muflih = chip(getString(R.string.dzikir_source_muflih), () -> {
                DzikirAudio.setSource(this, true);
                if (!DzikirAudio.ready(this)) DzikirAudio.download(this, false);
                fill[0].run(); refreshPlayer();
            });
            muflih.setOn(DzikirAudio.muflih(this));
            box.addView(chipRow(bawaan, muflih));
            box.addView(caption(getString(R.string.dzikir_audio_caption)));
            Key dl = chip(getString(DzikirAudio.downloading ? R.string.dzikir_audio_busy : R.string.dzikir_audio_redownload), () -> {
                DzikirAudio.download(this, true);
                audioDialogBusy = DzikirAudio.downloading;
                fill[0].run();
            });
            box.addView(chipRow(dl));
            box.addView(hint(getString(DzikirAudio.muflih(this) ? R.string.dzikir_audio_credit_muflih : R.string.dzikir_audio_credit)));
        };
        fill[0].run();
        audioDialog = fill[0];
        audioDialogBusy = DzikirAudio.downloading;
        SettingsActivity.showDark(new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.dzikir_audio_menu)
                .setView(box)
                .setOnDismissListener(d -> audioDialog = null)
                .setPositiveButton(R.string.quran_mode_done, null));
    }

    /** Status pemutar dan unduhan berubah: perbarui bar pemutar, ikuti bacaan dan hitungan dari pemutar. */
    void refreshPlayer() {
        if (kPlay == null || items.isEmpty()) return;
        if (audioDialog != null && audioDialogBusy != DzikirAudio.downloading) {
            audioDialogBusy = DzikirAudio.downloading;
            audioDialog.run();
        }
        boolean ready = DzikirAudio.ready(this), here = here();
        if (playAfterDownload && !DzikirAudio.downloading) {
            playAfterDownload = false;
            if (ready) { DzikirService.play(this, period, cur); return; }
        }
        kPlay.setLabel(getString(playingHere() ? R.string.dzikir_pause : R.string.dzikir_play));
        if (cFull != null) cFull.setOn(playingHere());
        refreshFullScreen();
        cMode.setLabel(getString(DzikirService.single ? R.string.dzikir_mode_single : R.string.dzikir_mode_continue));
        cMode.setOn(DzikirService.single);
        int color = AMBER;
        String s;
        if (DzikirAudio.downloading) {
            s = getString(R.string.dzikir_audio_downloading, DzikirAudio.done, DzikirAudio.total);
        } else if (DzikirAudio.failed) {
            s = getString(R.string.dzikir_audio_failed);
        } else if (!ready) {
            s = getString(R.string.dzikir_audio_none);
            color = DIM;
        } else if (here && DzikirService.missing) {
            s = getString(R.string.dzikir_audio_missing);
        } else if (here && DzikirService.reps > 0) {
            s = (DzikirService.playing ? "▶  " : "❚❚  ") + getString(R.string.dzikir_now, DzikirService.index + 1,
                    Math.min(DzikirService.rep + 1, DzikirService.reps), DzikirService.reps);
            if (!DzikirService.playing) color = DIM;
        } else {
            s = getString(R.string.dzikir_audio_ready);
            color = DIM;
        }
        npSub.setText(s);
        npSub.setTextColor(color);
        if (here) {
            counts = loadCounts();
            if (DzikirService.playing && DzikirService.index != followed) {
                followed = DzikirService.index;
                show(followed);
            } else {
                counter.invalidate();
                adapter.notifyDataSetChanged();
            }
        }
        if (DzikirAudio.update && !DzikirAudio.updateAsked && !DzikirAudio.downloading) askUpdate();
    }

    // ---------------------------------------------------------------- layout


    // Ukuran layar dalam dp: daftar di kiri (landscape) atau di atas (portrait).
    float wDp, hDp;
    boolean portrait, narrow;
    int screenW, screenH;

    void measureScreen() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        wDp = dm.widthPixels / dm.density;
        hDp = dm.heightPixels / dm.density;
        portrait = hDp > wDp;
        narrow = (wDp - (portrait ? 0 : listDp())) < 720;
        screenW = getResources().getConfiguration().screenWidthDp;
        screenH = getResources().getConfiguration().screenHeightDp;
    }

    float listDp() { return Math.max(220, Math.min(380, wDp * 0.27f)); }

    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (c.screenWidthDp != screenW || c.screenHeightDp != screenH) recreate();
    }

    View buildUi() {
        measureScreen();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(portrait ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        Theme.fill(row);
        row.setFitsSystemWindows(true);

        // Kiri: judul, pilihan pagi/petang, daftar bacaan
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(px(24), px(20), px(24), px(14));
        title = text(getString(R.string.dzikir_title), fHeavy, 34, TEXT);
        head.addView(title);
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        cPagi = chip(getString(R.string.dzikir_pagi), () -> open(PAGI));
        cPetang = chip(getString(R.string.dzikir_petang), () -> open(PETANG));
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, px(44), 1f);
        c1.topMargin = px(12);
        chips.addView(cPagi, c1);
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, px(44), 1f);
        c2.topMargin = px(12);
        c2.leftMargin = px(10);
        chips.addView(cPetang, c2);
        head.addView(chips);
        left.addView(head);
        left.addView(rule(), new LinearLayout.LayoutParams(MATCH, px(1)));
        list = new ListView(this);
        list.setDivider(new ColorDrawable(LINE));
        list.setDividerHeight(px(1));
        list.setSelector(new ColorDrawable(0));
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setVerticalScrollBarEnabled(false);
        adapter = new ItemAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> pickItem(pos));
        left.addView(list, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        row.addView(left, portrait ? new LinearLayout.LayoutParams(MATCH, px(hDp * 0.34f))
                : new LinearLayout.LayoutParams(px(listDp()), MATCH));
        row.addView(rule(), portrait ? new LinearLayout.LayoutParams(MATCH, px(1)) : new LinearLayout.LayoutParams(px(1), MATCH));

        // Kanan: teks bacaan dan penghitung
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(px(28), px(20), px(28), px(20));
        step = text("", fMonoBold, 11, AMBER);
        step.setLetterSpacing(0.2f);
        body.addView(step);
        arab = new TextView(this);
        arab.setTypeface(fArab);
        arab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        arab.setTextColor(TEXT);
        arab.setGravity(Gravity.RIGHT); // RIGHT, bukan END: dengan arah RTL, END berarti kiri
        arab.setTextDirection(View.TEXT_DIRECTION_RTL);
        arab.setLineSpacing(0, 1.3f);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(MATCH, WRAP);
        al.topMargin = px(10);
        body.addView(arab, al);
        latin = serif(15, AMBER & 0xCCFFFFFF);
        body.addView(latin, margin(14));
        meaning = serif(17, SOFT);
        body.addView(meaning, margin(10));
        note = text("", fMono, 11, DIM);
        note.setLetterSpacing(0.15f);
        body.addView(note, margin(10));
        scroll.addView(body);
        right.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        // Pemutar audio: mode di kiri, jauh dari PUTAR (sambil menyetir ketukan mudah meleset).
        right.addView(rule(), new LinearLayout.LayoutParams(MATCH, px(1)));
        LinearLayout player = new LinearLayout(this);
        player.setOrientation(LinearLayout.HORIZONTAL);
        player.setGravity(Gravity.CENTER_VERTICAL);
        player.setPadding(px(20), px(8), px(20), px(8));
        cMode = chip("", this::showAudioDialog);
        player.addView(cMode, new LinearLayout.LayoutParams(WRAP, px(48)));
        npSub = text("", fMonoBold, 11, DIM);
        npSub.setLetterSpacing(0.15f);
        npSub.setSingleLine(true);
        npSub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, WRAP, 1f);
        sl.leftMargin = px(16);
        sl.rightMargin = px(16);
        player.addView(npSub, sl);
        kPlay = new Key(this, fMonoBold, getString(R.string.dzikir_play), true, this::togglePlay).textSp(12);
        kPlay.minWidth = px(narrow ? 110 : 150);
        player.addView(kPlay, new LinearLayout.LayoutParams(WRAP, px(48)));
        // Layar penuh: ikon saja, persegi setinggi tombol PUTAR/JEDA, tepat di sampingnya.
        cFull = chip("⛶", this::openFullScreen).textSp(20);
        cFull.setContentDescription(getString(R.string.quran_fullscreen));
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(px(48), px(48));
        fl.leftMargin = px(10);
        player.addView(cFull, fl);
        right.addView(player, new LinearLayout.LayoutParams(MATCH, px(64)));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(PANEL);
        bar.setPadding(px(20), px(12), px(20), px(12));
        bar.addView(chip(narrow ? "‹" : getString(R.string.dzikir_prev), () -> stepBy(-1)),
                new LinearLayout.LayoutParams(narrow ? px(72) : WRAP, px(72)));
        counter = new Counter();
        LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0, px(72), 1f);
        kl.leftMargin = px(12);
        kl.rightMargin = px(12);
        bar.addView(counter, kl);
        bar.addView(chip(narrow ? "›" : getString(R.string.dzikir_next), () -> stepBy(1)),
                new LinearLayout.LayoutParams(narrow ? px(72) : WRAP, px(72)));
        right.addView(bar, new LinearLayout.LayoutParams(MATCH, px(96)));
        row.addView(right, portrait ? new LinearLayout.LayoutParams(MATCH, 0, 1f) : new LinearLayout.LayoutParams(0, MATCH, 1f));
        FrameLayout root = new FrameLayout(this);
        root.addView(row, new FrameLayout.LayoutParams(MATCH, MATCH));
        root.addView(buildFullScreen(), new FrameLayout.LayoutParams(MATCH, MATCH));
        return root;
    }

    // ---------------------------------------------------------------- layar penuh

    View buildFullScreen() {
        fsRoot = new LinearLayout(this);
        fsRoot.setOrientation(LinearLayout.VERTICAL);
        fsRoot.setPadding(px(28), px(20), px(28), px(16));
        Theme.fill(fsRoot);
        fsRoot.setClickable(true);
        fsRoot.setVisibility(View.GONE);

        LinearLayout top = fsTop = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, WRAP, 1f));
        top.addView(chip("✕  " + getString(R.string.quran_close), this::closeFullScreen),
                new LinearLayout.LayoutParams(WRAP, px(52)));
        fsRoot.addView(top);

        fsArab = new SweepTextView(this);
        fsArab.setTypeface(fArab);
        fsArab.setTextColor(TEXT);
        fsArab.setGravity(Gravity.CENTER);
        fsArab.setTextDirection(View.TEXT_DIRECTION_RTL);
        fsArab.setLineSpacing(0, 1.25f);
        fsRoot.addView(fsArab, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        LinearLayout controls = fsControls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        controls.addView(chip("‹", () -> stepBy(-1)), new LinearLayout.LayoutParams(px(92), px(64)));
        kPlayFs = new Key(this, fMonoBold, getString(R.string.dzikir_play), true, this::togglePlay).textSp(12);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(150), px(64));
        pl.leftMargin = px(10);
        pl.rightMargin = px(10);
        controls.addView(kPlayFs, pl);
        controls.addView(chip("›", () -> stepBy(1)), new LinearLayout.LayoutParams(px(92), px(64)));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(MATCH, px(64));
        cl.topMargin = px(14);
        fsRoot.addView(controls, cl);
        return fsRoot;
    }

    void openFullScreen() {
        if (items.isEmpty()) return;
        fullScreen = true;
        fsRoot.setVisibility(View.VISIBLE);
        pokeFsControls();
        fsHandler.removeCallbacks(fsTick);
        fsHandler.post(fsTick);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        refreshFullScreen();
    }

    void closeFullScreen() {
        fullScreen = false;
        fsHandler.removeCallbacks(fsHide);
        fsHandler.removeCallbacks(fsTick);
        fsRoot.setVisibility(View.GONE);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        Theme.apply(this);
    }

    @Override public void onBackPressed() {
        if (fullScreen) closeFullScreen();
        else super.onBackPressed();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (fullScreen && e.getActionMasked() == MotionEvent.ACTION_DOWN) pokeFsControls();
        return super.dispatchTouchEvent(e);
    }

    void pokeFsControls() {
        if (fsTop == null) return;
        boolean wasHidden = !fsControlsShown;
        fsControlsShown = true;
        for (View v : new View[]{fsTop, fsControls}) {
            v.animate().cancel();
            v.setVisibility(View.VISIBLE);
            v.setAlpha(1f);
        }
        fsHandler.removeCallbacks(fsHide);
        fsHandler.postDelayed(fsHide, 3500);
        if (wasHidden && fullScreen) refreshFullScreen();
    }

    void hideFsControls() {
        if (!fullScreen || fsTop == null || !fsControlsShown) return;
        fsControlsShown = false;
        // Sembunyi langsung tanpa animasi alpha: animasi + gambar ulang sapuan membuat
        // sebagian emulator/headunit menampilkan layar hitam penuh.
        for (View v : new View[]{fsTop, fsControls}) {
            v.animate().cancel();
            v.setAlpha(1f);
            v.setVisibility(View.GONE);
        }
        fsRoot.setAlpha(1f);
        fsArab.setAlpha(1f);
        refreshFullScreen();
        fsRoot.requestLayout();
        fsRoot.invalidate();
    }

    /** Isi layar penuh: hanya huruf Arab dan navigasi, mengikuti bacaan yang diputar/ditampilkan. */
    void refreshFullScreen() {
        if (!fullScreen || fsRoot == null || items.isEmpty()) return;
        int i = here() ? Math.min(DzikirService.index, items.size() - 1) : cur;
        Item it = items.get(i);
        fsArab.setText(it.arabic);
        fsCharCum = tajwidCharCum(it.arabic);
        fsLastPos = -1;
        highlightSweep();
        if (kPlayFs != null) kPlayFs.setLabel(getString(playingHere() ? R.string.dzikir_pause : R.string.dzikir_play));
        float availW = Math.max(200, wDp - 56);
        float availH = Math.max(160, hDp - 36 - (fsControlsShown ? 130 : 0));
        fsArab.setTextSize(TypedValue.COMPLEX_UNIT_SP, fitSp(it.arabic, fArab, availW, availH,
                15, Math.min(190, Math.min(wDp, hDp) * 0.32f), 1.25f));
    }

    /**
     * Sapuan warna kanan ke kiri mengikuti audio dzikir. Bila potongan audionya per ayat
     * (basmalah, lalu ayat 1, 2, ...), sapuan dipetakan ke potongan teks ayat itu juga,
     * jadi batas ayat selalu tepat; di dalam ayat kecepatannya berbobot kaidah tajwid.
     */
    void highlightSweep() {
        if (fsArab == null) return;
        if (!here()) {
            if (fsArab.sweepFrac != 0f) { fsArab.sweepFrac = 0f; fsArab.invalidate(); }
            return;
        }
        float frac = sweepFrac();
        int pos = Math.round(frac * 10000);
        if (pos == fsLastPos) return;
        fsLastPos = pos;
        fsArab.sweepFrac = frac;
        fsArab.invalidate();
    }

    float sweepFrac() {
        int clip = DzikirService.clipIndex(), clips = DzikirService.clipCount();
        if (DzikirService.clipName(clip).endsWith("audhubillah")) return 0f; // ta'awwudz: belum masuk teks
        int intro = DzikirService.clipName(0).endsWith("audhubillah") ? 1 : 0;
        float[] seg = segmentBounds();
        if (seg != null && seg.length - 1 == clips - intro && clip >= intro) {
            int k = clip - intro;
            return seg[k] + DzikirService.clipFrac() * (seg[k + 1] - seg[k]);
        }
        return DzikirService.positionFrac();
    }

    String segText;
    float[] segBounds;

    /**
     * Batas fraksi teks per potongan bacaan: basmalah (bila teks diawali basmalah),
     * lalu tiap ayat yang diakhiri penanda nomor ayat "(١)" dan seterusnya.
     * Null bila teks tidak berbentuk surat berayat.
     */
    float[] segmentBounds() {
        if (items.isEmpty() || fsCharCum == null) return null;
        String ar = items.get(here() ? Math.min(DzikirService.index, items.size() - 1) : cur).arabic;
        if (ar.equals(segText)) return segBounds;
        segText = ar;
        segBounds = null;
        java.util.List<Integer> cuts = new java.util.ArrayList<>();
        String basmalah = "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ";
        if (ar.startsWith(basmalah)) cuts.add(basmalah.length());
        for (int i = 0; i < ar.length(); i++) {
            if (ar.charAt(i) == '(') {
                int close = ar.indexOf(')', i);
                if (close > i && close - i <= 4) cuts.add(close + 1);
            }
        }
        if (cuts.size() < 2) return null;
        float[] bounds = new float[cuts.size() + 1];
        bounds[0] = 0f;
        for (int i = 0; i < cuts.size(); i++) bounds[i + 1] = fsCharCum[Math.min(cuts.get(i), ar.length())];
        bounds[bounds.length - 1] = 1f;
        segBounds = bounds;
        return segBounds;
    }

    /** TextView Arab layar penuh dengan sapuan warna kanan-ke-kiri di atas teks dasar. */
    class SweepTextView extends TextView {
        float sweepFrac;

        SweepTextView(Context c) { super(c); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            Layout layout = getLayout();
            if (layout == null || sweepFrac <= 0f || fsCharCum == null) return;
            int textLen = getText().length();
            float offsetY = getPaddingTop()
                    + Math.max(0, (getHeight() - getPaddingTop() - getPaddingBottom() - layout.getHeight()) / 2f);
            int oldColor = getPaint().getColor();
            getPaint().setColor(AMBER);
            for (int line = 0; line < layout.getLineCount(); line++) {
                int ls = Math.min(layout.getLineStart(line), textLen);
                int le = Math.min(layout.getLineEnd(line), textLen);
                float startFrac = fsCharCum[ls], endFrac = fsCharCum[le];
                if (sweepFrac <= startFrac) break;
                float fill = endFrac > startFrac
                        ? Math.min(1f, (sweepFrac - startFrac) / (endFrac - startFrac)) : 1f;
                float left = getPaddingLeft() + layout.getLineLeft(line);
                float right = getPaddingLeft() + layout.getLineRight(line);
                float clipLeft = right - fill * (right - left);
                int save = canvas.save();
                canvas.clipRect(clipLeft, offsetY + layout.getLineTop(line),
                        right, offsetY + layout.getLineBottom(line));
                canvas.translate(getPaddingLeft(), offsetY);
                layout.draw(canvas);
                canvas.restoreToCount(save);
            }
            getPaint().setColor(oldColor);
        }
    }

    /**
     * Bobot lama baca tiap gugus huruf mengikuti kaidah tajwid baku (satuan: harakat).
     * Huruf berharakat 1; mad thabi'i menambah 1 (total 2); mad bertanda maddah ±5;
     * ghunnah (nun/mim bertasydid, ikhfa, iqlab, idgham bighunnah) ±2; tasydid menambah 1;
     * qalqalah sukun sedikit lebih lama; tanda waqaf dan akhir ayat ada jeda napas.
     * Hamzah washal di tengah bacaan gugur. Total bobot dipetakan ke durasi file murotal,
     * jadi sapuan warna melambat di mad/ghunnah/waqaf dan cepat di huruf pendek.
     */
    float[] tajwidCharCum(String ar) {
        // Gugus = satu huruf dasar + harakat/tanda yang menempel padanya.
        java.util.List<int[]> cl = new java.util.ArrayList<>();   // mulai, akhir, indeks kata
        java.util.List<String> marks = new java.util.ArrayList<>();
        java.util.List<int[]> bounds = new java.util.ArrayList<>();
        int n = ar.length(), word = -1, wordStart = -1;
        for (int i = 0; i < n; i++) {
            char c = ar.charAt(i);
            if (c == ' ') {
                if (wordStart >= 0) { bounds.add(new int[]{wordStart, i}); wordStart = -1; }
                continue;
            }
            boolean mark = Character.getType(c) == Character.NON_SPACING_MARK || c == 'ـ';
            if (!mark) {
                if (wordStart < 0) { wordStart = i; word++; }
                cl.add(new int[]{i, i + 1, word});
                marks.add("");
            } else if (!cl.isEmpty()) {
                int[] last = cl.get(cl.size() - 1);
                last[1] = i + 1;
                marks.set(marks.size() - 1, marks.get(marks.size() - 1) + c);
            }
        }
        if (wordStart >= 0) bounds.add(new int[]{wordStart, n});

        float[] cw = new float[cl.size()];
        for (int k = 0; k < cl.size(); k++) {
            char base = ar.charAt(cl.get(k)[0]);
            String m = marks.get(k);
            boolean fathah = m.indexOf('َ') >= 0, dammah = m.indexOf('ُ') >= 0, kasrah = m.indexOf('ِ') >= 0;
            boolean tanwin = m.indexOf('ً') >= 0 || m.indexOf('ٌ') >= 0 || m.indexOf('ٍ') >= 0;
            boolean sukun = m.indexOf('ْ') >= 0, shadda = m.indexOf('ّ') >= 0;
            boolean maddah = m.indexOf('ٓ') >= 0, supAlef = m.indexOf('ٰ') >= 0;
            boolean waqaf = false;
            for (int j = 0; j < m.length(); j++) if (m.charAt(j) >= 'ۖ' && m.charAt(j) <= 'ۜ') waqaf = true;
            char nextBase = k + 1 < cl.size() ? ar.charAt(cl.get(k + 1)[0]) : 0;
            String prevMarks = k > 0 ? marks.get(k - 1) : "";
            float w;
            if (base == 'ٱ') {
                w = k == 0 ? 1f : 0.15f;                       // hamzah washal gugur di tengah
            } else if (base == 'آ') {
                w = maddah ? 5f : 2.5f;                        // mad badal / lazim
            } else if ((base == 'ا' || base == 'ى' || base == 'و' || base == 'ي')
                    && !fathah && !dammah && !kasrah && !tanwin && !shadda
                    && ((base == 'ا' || base == 'ى') && prevMarks.indexOf('َ') >= 0
                        || base == 'و' && prevMarks.indexOf('ُ') >= 0
                        || base == 'ي' && prevMarks.indexOf('ِ') >= 0)) {
                w = maddah ? 4f : 1f;                          // mad thabi'i: total 2 harakat
            } else if (fathah || dammah || kasrah || tanwin) {
                w = 1f;
            } else if (sukun) {
                w = 0.8f;
            } else {
                w = 0.3f;                                       // huruf gugur/asimilasi (mis. lam syamsiyah)
            }
            if (shadda) w += 0.9f;                              // tasydid
            if (shadda && (base == 'ن' || base == 'م')) w += 1.1f; // ghunnah 2 harakat
            if (supAlef) w += 1f;                               // mad dengan alif kecil
            if (maddah && base != 'آ' && w < 4f) w += 3f;       // mad wajib/jaiz/lazim
            if (sukun && "قطبجد".indexOf(base) >= 0) w += 0.35f; // qalqalah
            // Nun sukun / tanwin bertemu huruf berikutnya.
            if ((base == 'ن' && sukun) || tanwin) {
                if ("ينمو".indexOf(nextBase) >= 0) w += 1.2f;   // idgham bighunnah
                else if (nextBase == 'ب') w += 1.2f;            // iqlab
                else if ("تثجدذزسشصضطظفقك".indexOf(nextBase) >= 0) w += 1.2f; // ikhfa
                else if (nextBase == 'ل' || nextBase == 'ر') w += 0.3f;       // idgham bilaghunnah
                // huruf halq (ء ه ع ح غ خ): izhar, tanpa tambahan
            }
            if (base == 'م' && sukun && (nextBase == 'ب' || nextBase == 'م')) w += 1.2f; // ikhfa/idgham syafawi
            if (waqaf) w += 2.8f;                               // jeda waqaf
            cw[k] = Math.max(0.1f, w);
        }
        if (cw.length > 0) cw[cw.length - 1] += 1.8f;          // waqaf akhir ayat

        float total = 0;
        for (float v : cw) total += v;
        // Bobot kumulatif per karakter, untuk memetakan posisi sapuan warna ke baris teks.
        float[] fsCharCum = new float[n + 1];
        float cacc = 0;
        for (int k = 0; k < cl.size(); k++) {
            int st = cl.get(k)[0], en = cl.get(k)[1];
            float per = cw[k] / Math.max(1, en - st);
            for (int j = st; j < en; j++) { cacc += per; fsCharCum[j + 1] = total > 0 ? cacc / total : 1f; }
        }
        fsCharCum[n] = 1f;
        for (int j = 1; j <= n; j++) if (fsCharCum[j] == 0) fsCharCum[j] = fsCharCum[j - 1];
        return fsCharCum;
    }


    float fitSp(String text, Typeface tf, float wDpBox, float hDpBox, float min, float max, float spacing) {
        if (text == null || text.isEmpty() || max <= min) return min;
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(tf);
        float lo = min, hi = max;
        for (int i = 0; i < 18; i++) {
            float mid = (lo + hi) / 2f;
            paint.setTextSize(mid * sp);
            StaticLayout layout = new StaticLayout(text, paint, Math.max(1, px(wDpBox)),
                    Layout.Alignment.ALIGN_CENTER, spacing, 0, true);
            if (layout.getHeight() <= hDpBox * dp) lo = mid;
            else hi = mid;
        }
        return lo;
    }

    float measureHeightDp(String text, Typeface tf, float spSize, float wDpBox, float spacing) {
        if (text == null || text.isEmpty()) return 0;
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(tf);
        paint.setTextSize(spSize * sp);
        return new StaticLayout(text, paint, Math.max(1, px(wDpBox)),
                Layout.Alignment.ALIGN_CENTER, spacing, 0, true).getHeight() / dp;
    }

    // ---------------------------------------------------------------- helpers

    Typeface font(String file, String axes) { return Compat.font(getAssets(), file, axes, Typeface.DEFAULT); }

    TextView text(String s, Typeface tf, float size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTypeface(tf);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    TextView serif(float size, int color) {
        TextView t = text("", fSerif, size, color);
        t.setLineSpacing(0, 1.3f);
        return t;
    }

    LinearLayout.LayoutParams margin(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = px(top);
        return lp;
    }

    View rule() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        return v;
    }

    TextView caption(String s) {
        TextView t = text(s, fMonoBold, 11, DIM);
        t.setLetterSpacing(0.2f);
        t.setPadding(0, px(20), 0, px(10));
        return t;
    }

    TextView hint(String s) {
        TextView t = serif(16, SOFT);
        t.setText(s);
        t.setPadding(0, px(14), 0, 0);
        return t;
    }

    LinearLayout chipRow(Key... chips) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < chips.length; i++) {
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(WRAP, px(48));
            if (i > 0) l.leftMargin = px(8);
            row.addView(chips[i], l);
        }
        return row;
    }

    int px(float v) { return Math.round(v * dp); }

    float sp(float v) { return v * sp; }

    // ---------------------------------------------------------------- views

    /** Tombol pilihan: menyala = aksen, mati = latar bergaris. */
    Key chip(String label, Runnable click) {
        return new Key(this, fMonoBold, label, false, click).textSp(12).off(BG, TEXT);
    }

    /** Tombol hitung besar: "2 / 3" dan petunjuk, dengan pita progres di bawah; terang saat ditekan. */
    class Counter extends View {
        boolean down;
        final Paint fill = new Paint(), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), big = new Paint(Paint.ANTI_ALIAS_FLAG),
                small = new Paint(Paint.ANTI_ALIAS_FLAG);
        final String sDone = getString(R.string.dzikir_done), sFinished = getString(R.string.dzikir_hint_finished),
                sFull = getString(R.string.dzikir_hint_full), sCount = getString(R.string.dzikir_hint_count),
                sShortFull = getString(R.string.dzikir_short_full), sShortCount = getString(R.string.dzikir_short_count);

        Counter() {
            super(DzikirActivity.this);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(px(1));
            big.setTypeface(fHeavy);
            big.setTextSize(sp(34));
            big.setTextAlign(Paint.Align.CENTER);
            small.setTypeface(fMonoBold);
            small.setTextSize(sp(10));
            small.setLetterSpacing(0.25f);
            small.setTextAlign(Paint.Align.CENTER);
            setClickable(true);
            setOnClickListener(v -> count());
        }

        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            if (isPressed() != down) { down = isPressed(); invalidate(); }
        }

        @Override protected void onDraw(Canvas c) {
            if (items.isEmpty()) return;
            int w = getWidth(), h = getHeight();
            Item it = items.get(cur);
            boolean finished = allDone(), full = done(cur);
            Theme.panel(c, fill, stroke, w, h, down ? TEXT : AMBER, false);
            // Progres bacaan ini sebagai pita gelap di bawah tombol.
            fill.setColor(0x33000000);
            Theme.clip(c, w, h);
            c.drawRect(0, h - px(6), w * Math.min(1f, counts[cur] / (float) it.count), h, fill);
            c.restore();
            big.setColor(INK);
            small.setColor(INK);
            String n = finished ? sDone : Math.min(counts[cur], it.count) + " / " + it.count;
            String hint = finished ? sFinished : full ? sFull : sCount;
            if (small.measureText(hint) > w - px(16)) hint = finished ? "ALHAMDULILLAH" : full ? sShortFull : sShortCount;
            c.drawText(n, w / 2f, px(40), big);
            c.drawText(hint, w / 2f, px(60), small);
        }
    }

    class Row extends View {
        int i;
        boolean down;
        final Paint fill = new Paint();
        final TextPaint num = new TextPaint(Paint.ANTI_ALIAS_FLAG), name = new TextPaint(Paint.ANTI_ALIAS_FLAG),
                meta = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        final String sDone = getString(R.string.dzikir_done);

        Row() {
            super(DzikirActivity.this);
            num.setTypeface(fMono);
            num.setTextSize(sp(11));
            name.setTypeface(fBold);
            name.setTextSize(sp(19));
            name.setLetterSpacing(0.02f);
            meta.setTypeface(fMono);
            meta.setTextSize(sp(9));
            meta.setLetterSpacing(0.15f);
            setLayoutParams(new AbsListView.LayoutParams(MATCH, px(66)));
        }

        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            if (isPressed() != down) { down = isPressed(); invalidate(); }
        }

        @Override protected void onDraw(Canvas c) {
            if (i >= items.size()) return;
            Item it = items.get(i);
            int w = getWidth(), h = getHeight();
            boolean sel = i == cur, ok = done(i);
            if (down || sel) {
                fill.setColor(down ? PANEL : ACTIVE);
                c.drawRect(0, 0, w, h, fill);
            }
            if (sel) {
                fill.setColor(AMBER);
                c.drawRect(0, 0, px(4), h, fill);
            }
            num.setColor(ok ? AMBER : sel ? TEXT : DIM);
            c.drawText(ok ? "✓" : String.format(Locale.US, "%02d", i + 1), px(22), px(38), num);
            float x = px(62), avail = w - x - px(18);
            name.setColor(ok ? DIM : TEXT);
            CharSequence n = TextUtils.ellipsize(it.title, name, avail, TextUtils.TruncateAt.END);
            c.drawText(n, 0, n.length(), x, px(32), name);
            meta.setColor(ok ? AMBER : FAINT);
            String m = ok ? sDone : Math.min(counts[i], it.count) + " / " + it.count + "×";
            c.drawText(m, x, px(52), meta);
        }
    }

    class ItemAdapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View v, ViewGroup parent) {
            Row r = v instanceof Row ? (Row) v : new Row();
            r.i = i;
            r.invalidate();
            return r;
        }
    }
}
