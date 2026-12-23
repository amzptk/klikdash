package com.ashafizullah.klikdash;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.Locale;

import static com.ashafizullah.klikdash.HomeActivity.ACTIVE;
import static com.ashafizullah.klikdash.HomeActivity.AMBER;
import static com.ashafizullah.klikdash.HomeActivity.BG;
import static com.ashafizullah.klikdash.HomeActivity.DIM;
import static com.ashafizullah.klikdash.HomeActivity.INK;
import static com.ashafizullah.klikdash.HomeActivity.LINE;
import static com.ashafizullah.klikdash.HomeActivity.PANEL;
import static com.ashafizullah.klikdash.HomeActivity.SOFT;
import static com.ashafizullah.klikdash.HomeActivity.TEXT;

/** Al-Qur'an offline: daftar surah di kiri, mushaf + terjemahan di kanan, pemutar di bawah. */
public class QuranActivity extends Activity {

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    float dp, sp;
    Typeface fHeavy, fBold, fMono, fMonoBold, fArab, fSerif;
    SharedPreferences prefs;

    int surah = 1;            // surah yang sedang ditampilkan
    int followed = -1;        // indeks global ayat terakhir yang diikuti scroll
    int followedSurah = -1;   // surah pemutar yang terakhir diikuti tampilan
    boolean showLatin, showIndo;
    /** Antarmuka English: terjemahan dari quran-en.txt (Saheeh International), bukan terjemahan Kemenag. */
    boolean en;

    ListView surahList, ayahList;
    SurahAdapter surahAdapter;
    AyahAdapter ayahAdapter;
    TextView hNo, hTitle, hMeta, hArab, npTitle, npSub, loading;
    Key cLatin, cIndo, cMode, cDl, cFull;
    /** Jumlah file audio tersimpan per surah (indeks 1..114), diperbarui tiap status pemutar berubah. */
    int[] have = new int[QuranData.SURAH_COUNT + 1];
    PlayKey kPrev, kPlay, kNext;
    // Layar penuh ayat yang sedang diputar: teks Arab sebesar yang muat di layar.
    LinearLayout fsRoot, fsTop, fsControls;
    TextView fsMeta, fsLatin, fsIndo;
    SweepTextView fsArab;
    PlayKey kPrevFs, kPlayFs, kNextFs;
    boolean fullScreen;
    boolean fsControlsShown = true;
    /** Sorotan kata ala lirik: batas & bobot tiap kata ayat yang tampil, mengikuti posisi murotal. */
    String fsArabText = "";
    int[] fsWordStart, fsWordEnd;
    float[] fsWordCum;
    float[] fsCharCum;
    int fsWordIndex = -1;
    int fsLastPos = -1;
    final Runnable fsTick = new Runnable() {
        @Override public void run() {
            if (!fullScreen) return;
            highlightWord();
            fsHandler.postDelayed(this, 50);
        }
    };
    /** Tombol navigasi layar penuh hilang sendiri bila layar tidak disentuh beberapa detik. */
    final Handler fsHandler = new Handler(Looper.getMainLooper());
    final Runnable fsHide = this::hideFsControls;

    final Runnable onService = this::refreshPlayer;

    int themeBuilt;

    @Override protected void attachBaseContext(Context base) { super.attachBaseContext(Lang.wrap(base)); }

    @Override protected void onCreate(Bundle b) {
        themeBuilt = Theme.apply(this);
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        sp = getResources().getDisplayMetrics().scaledDensity;
        en = Lang.en();
        prefs = getSharedPreferences("quran", MODE_PRIVATE);
        showLatin = prefs.getBoolean("latin", false);
        showIndo = prefs.getBoolean("indo", true);
        QuranService.loadState(this);

        fHeavy = font("display.ttf", "'opsz' 72, 'wght' 800");
        fBold = font("display.ttf", "'opsz' 36, 'wght' 700");
        fMono = font("mono.ttf", "'wdth' 100, 'wght' 400");
        fMonoBold = font("mono.ttf", "'wdth' 100, 'wght' 700");
        fArab = font("arabic.ttf", null);
        fSerif = font("serif.ttf", null);

        FrameLayout root = new FrameLayout(this);
        Theme.fill(root);
        root.setFitsSystemWindows(true);
        root.addView(buildUi(), MATCH, MATCH);
        root.addView(buildOverlay(), MATCH, MATCH);
        root.addView(buildFullScreen(), MATCH, MATCH);
        fullScreen = b != null && b.getBoolean("fullScreen", false);
        setContentView(root);

        if (QuranData.available(this)) loadText(); else askDownload();
    }

    // Layar pembuka: memuat teks, atau menawarkan unduh sekali bila APK tidak membawa teks.
    LinearLayout overlay;
    TextView loadSub;
    Key loadBtn, loadSkip;
    Runnable loadAction = this::downloadText;

    View buildOverlay() {
        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setGravity(Gravity.CENTER);
        Theme.fill(overlay);
        overlay.setClickable(true);
        loading = text("", fMonoBold, 14, AMBER);
        loading.setLetterSpacing(0.3f);
        overlay.addView(loading, new LinearLayout.LayoutParams(WRAP, WRAP));
        loadSub = text("", fSerif, 17, SOFT);
        loadSub.setSingleLine(false);
        loadSub.setGravity(Gravity.CENTER);
        loadSub.setMaxWidth(px(640));
        loadSub.setLineSpacing(0, 1.3f);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(WRAP, WRAP);
        sl.topMargin = px(16);
        overlay.addView(loadSub, sl);
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        loadBtn = chip(getString(R.string.quran_download_text), () -> loadAction.run());
        loadBtn.setOn(true);
        loadBtn.minWidth = px(220);
        btns.addView(loadBtn, new LinearLayout.LayoutParams(WRAP, px(56)));
        // Hanya untuk tawaran terjemahan English: mushaf tetap bisa dibaca tanpanya.
        loadSkip = chip(getString(R.string.quran_not_now), this::skipEn);
        loadSkip.setVisibility(View.GONE);
        LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(WRAP, px(56));
        kl.leftMargin = px(12);
        btns.addView(loadSkip, kl);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(WRAP, WRAP);
        bl.topMargin = px(28);
        overlay.addView(btns, bl);
        return overlay;
    }

    void loadText() {
        overlay.setVisibility(View.VISIBLE);
        loading.setText(R.string.quran_loading);
        loadSub.setVisibility(View.GONE);
        loadBtn.setVisibility(View.GONE);
        loadSkip.setVisibility(View.GONE);
        new Thread(() -> {
            try {
                QuranData.load(this);
            } catch (Exception e) {
                android.util.Log.w("KlikDash", "Muat teks Al-Qur'an gagal", e);
                // Hasil unduhan rusak: buang, lalu pakai teks bawaan APK bila ada, atau tawarkan unduh ulang.
                boolean dropped = QuranData.dropDownloaded(this);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!dropped) loading.setText(R.string.quran_load_failed);
                    else if (QuranData.available(this)) loadText();
                    else askDownload();
                });
                return;
            }
            if (en && QuranData.availableEn(this)) {
                try {
                    QuranData.loadEn(this);
                } catch (Exception e) {
                    android.util.Log.w("KlikDash", "Muat terjemahan English gagal", e);
                }
            }
            runOnUiThread(this::onLoaded);
        }, "quran-load").start();
    }

    void askDownload() {
        loading.setText(R.string.quran_missing_title);
        loadSub.setText(R.string.quran_missing_desc);
        loadSub.setVisibility(View.VISIBLE);
        loadAction = this::downloadText;
        loadBtn.setLabel(getString(R.string.quran_download_text));
        loadBtn.setVisibility(View.VISIBLE);
    }

    /** Mushaf dari equran.id; di antarmuka English langsung disusul terjemahan English (gagal pun mushaf tetap bisa dibaca). */
    void downloadText() {
        loadBtn.setVisibility(View.GONE);
        loadSkip.setVisibility(View.GONE);
        loadSub.setVisibility(View.GONE);
        loading.setText(getString(R.string.quran_downloading, 0, QuranData.SURAH_COUNT));
        new Thread(() -> {
            try {
                QuranData.download(this, (d, t) -> runOnUiThread(() ->
                        loading.setText(getString(R.string.quran_downloading, d, t))));
            } catch (Exception e) {
                android.util.Log.w("KlikDash", "Unduh teks Al-Qur'an gagal", e);
                runOnUiThread(() -> downloadFailed(this::downloadText, false));
                return;
            }
            if (en) {
                try {
                    QuranData.downloadEn(this, (d, t) -> runOnUiThread(() ->
                            loading.setText(getString(R.string.quran_en_downloading, d, t))));
                } catch (Exception e) {
                    android.util.Log.w("KlikDash", "Unduh terjemahan English gagal", e);
                }
            }
            runOnUiThread(this::loadText);
        }, "quran-download").start();
    }

    void downloadFailed(Runnable retry, boolean skippable) {
        loading.setText(R.string.quran_download_failed);
        loadSub.setText(R.string.quran_check_internet);
        loadSub.setVisibility(View.VISIBLE);
        loadAction = retry;
        loadBtn.setLabel(getString(R.string.quran_retry));
        loadBtn.setVisibility(View.VISIBLE);
        loadSkip.setVisibility(skippable ? View.VISIBLE : View.GONE);
    }

    /** Antarmuka English tanpa terjemahan English: tawarkan unduh (±1 MB); NANTI SAJA = mushaf tanpa terjemahan. */
    void askDownloadEn() {
        overlay.setVisibility(View.VISIBLE);
        loading.setText(R.string.quran_en_title);
        loadSub.setText(R.string.quran_en_desc);
        loadSub.setVisibility(View.VISIBLE);
        loadAction = this::downloadEn;
        loadBtn.setLabel(getString(R.string.quran_en_download));
        loadBtn.setVisibility(View.VISIBLE);
        loadSkip.setVisibility(View.VISIBLE);
    }

    void skipEn() {
        prefs.edit().putBoolean("enAsked", true).apply();
        overlay.setVisibility(View.GONE);
    }

    void downloadEn() {
        loadBtn.setVisibility(View.GONE);
        loadSkip.setVisibility(View.GONE);
        loadSub.setVisibility(View.GONE);
        loading.setText(getString(R.string.quran_en_downloading, 0, QuranData.SURAH_COUNT));
        new Thread(() -> {
            try {
                QuranData.downloadEn(this, (d, t) -> runOnUiThread(() ->
                        loading.setText(getString(R.string.quran_en_downloading, d, t))));
                QuranData.loadEn(this);
                runOnUiThread(() -> {
                    overlay.setVisibility(View.GONE);
                    showIndo = true;
                    prefs.edit().putBoolean("indo", true).apply();
                    syncTranslation();
                    header(QuranData.get(surah));
                    ayahAdapter.notifyDataSetChanged();
                    surahAdapter.notifyDataSetChanged();
                });
            } catch (Exception e) {
                android.util.Log.w("KlikDash", "Unduh terjemahan English gagal", e);
                runOnUiThread(() -> downloadFailed(this::downloadEn, true));
            }
        }, "quran-download-en").start();
    }

    void onLoaded() {
        overlay.setVisibility(View.GONE);
        if (fullScreen) showFullScreen();
        syncTranslation();
        surahAdapter.notifyDataSetChanged();
        open(QuranService.surah, QuranService.ayah);
        surahList.setSelectionFromTop(Math.max(0, surah - 3), 0);
        refreshPlayer();
        if (en && QuranData.en == null && !prefs.getBoolean("enAsked", false)) askDownloadEn();
    }

    /** Terjemahan tampil hanya bila ada dalam bahasa antarmuka. */
    boolean hasTranslation() { return !en || QuranData.en != null; }

    void syncTranslation() { cIndo.setOn(showIndo && hasTranslation()); }

    /** Terjemahan ayat (indeks global) dalam bahasa antarmuka, null bila belum diunduh. */
    String translation(int g) { return en ? (QuranData.en != null ? QuranData.en[g] : null) : QuranData.indo[g]; }

    String arti(QuranData.Surah q) { return en ? q.artiEn : q.arti; }

    String ayatCount(int n) { return getResources().getQuantityString(R.plurals.quran_ayat_count, n, n); }

    @Override protected void onResume() {
        super.onResume();
        if (Theme.stale(this, themeBuilt)) return;
        QuranService.listeners.add(onService);
        if (fullScreen && QuranData.loaded()) showFullScreen();
        followed = -1;
        followedSurah = -1;
        if (QuranData.loaded()) refreshPlayer();
    }

    @Override protected void onPause() {
        QuranService.listeners.remove(onService);
        super.onPause();
    }

    // ---------------------------------------------------------------- layout


    // Ukuran layar dalam dp: daftar di kiri (landscape) atau di atas (portrait); lebar dihitung, bukan ditulis mati.
    float wDp, hDp;
    boolean portrait, narrow;
    int screenW, screenH;

    void measureScreen() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        wDp = dm.widthPixels / dm.density;
        hDp = dm.heightPixels / dm.density;
        portrait = hDp > wDp;
        float listDp = portrait ? 0 : Math.max(220, Math.min(380, wDp * 0.27f));
        narrow = (wDp - listDp) < 720;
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

        // Kiri: daftar surah
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(px(24), px(20), px(24), px(16));
        head.addView(text(getString(R.string.quran_title), fHeavy, 34, TEXT));
        TextView sub = text(getString(R.string.quran_subtitle), fMono, 10, AMBER);
        sub.setLetterSpacing(0.25f);
        sub.setPadding(0, px(6), 0, 0);
        head.addView(sub);
        left.addView(head);
        left.addView(rule(), new LinearLayout.LayoutParams(MATCH, px(1)));

        surahList = list();
        surahAdapter = new SurahAdapter();
        surahList.setAdapter(surahAdapter);
        surahList.setOnItemClickListener((p, v, pos, id) -> pickSurah(pos + 1));
        left.addView(surahList, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        row.addView(left, portrait ? new LinearLayout.LayoutParams(MATCH, px(hDp * 0.34f))
                : new LinearLayout.LayoutParams(px(listDp()), MATCH));
        row.addView(rule(), portrait ? new LinearLayout.LayoutParams(MATCH, px(1)) : new LinearLayout.LayoutParams(px(1), MATCH));

        // Kanan: kepala surah, ayat, pemutar
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(px(28), px(14), px(24), px(14));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        hNo = text("", fMono, 10, AMBER);
        hNo.setLetterSpacing(0.25f);
        titles.addView(hNo);
        hTitle = text("", fHeavy, 34, TEXT);
        hTitle.setPadding(0, px(4), 0, px(4));
        titles.addView(hTitle);
        hMeta = text("", fMono, 10, DIM);
        hMeta.setLetterSpacing(0.15f);
        titles.addView(hMeta);
        hdr.addView(titles, new LinearLayout.LayoutParams(0, WRAP, 1f));
        hArab = text("", fArab, 34, TEXT);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(WRAP, WRAP);
        al.rightMargin = px(20);
        hdr.addView(hArab, al);
        if (narrow) hArab.setVisibility(View.GONE); // nama Arab tetap ada di daftar surah
        cDl = chip(getString(R.string.quran_chip_download), () -> {
            if (have[surah] < QuranData.count(surah)) QuranService.download(this, surah);
        });
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(WRAP, px(48));
        dl.rightMargin = px(10);
        hdr.addView(cDl, dl);
        cLatin = chip(getString(R.string.quran_chip_latin), () -> {
            showLatin = !showLatin;
            prefs.edit().putBoolean("latin", showLatin).apply();
            cLatin.setOn(showLatin);
            ayahAdapter.notifyDataSetChanged();
        });
        cLatin.setOn(showLatin);
        hdr.addView(cLatin, new LinearLayout.LayoutParams(WRAP, px(48)));
        cIndo = chip(getString(R.string.quran_chip_translation), () -> {
            if (!hasTranslation()) { askDownloadEn(); return; }
            showIndo = !showIndo;
            prefs.edit().putBoolean("indo", showIndo).apply();
            cIndo.setOn(showIndo);
            ayahAdapter.notifyDataSetChanged();
        });
        cIndo.setOn(showIndo && !en);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(WRAP, px(48));
        il.leftMargin = px(10);
        hdr.addView(cIndo, il);
        right.addView(hdr);
        right.addView(rule(), new LinearLayout.LayoutParams(MATCH, px(1)));

        ayahList = list();
        ayahAdapter = new AyahAdapter();
        ayahList.setAdapter(ayahAdapter);
        // Baris basmalah: mulai dari basmalah; baris ayat 1: langsung ayat 1 (juga saat basmalah sedang diputar).
        ayahList.setOnItemClickListener((p, v, pos, id) -> QuranService.play(this, surah, ayahAt(pos), pos < offset()));
        right.addView(ayahList, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        right.addView(buildPlayer(), new LinearLayout.LayoutParams(MATCH, px(92)));
        row.addView(right, portrait ? new LinearLayout.LayoutParams(MATCH, 0, 1f) : new LinearLayout.LayoutParams(0, MATCH, 1f));
        return row;
    }

    View buildPlayer() {
        LinearLayout bar = new LinearLayout(this) {
            final Paint p = new Paint();
            @Override protected void dispatchDraw(Canvas c) {
                p.setColor(PANEL);
                c.drawRect(0, 0, getWidth(), getHeight(), p);
                p.setColor(LINE);
                c.drawRect(0, 0, getWidth(), px(1), p);
                super.dispatchDraw(c);
            }
        };
        bar.setWillNotDraw(false);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(px(28), px(12), px(16), px(12));

        // Mode di kiri, jauh dari ⏭: sambil menyetir, ketukan ⏭ dulu sering meleset ke sini dan mengubah mode.
        cMode = chip("", this::showModeDialog);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(WRAP, px(64));
        ml.rightMargin = px(24);
        bar.addView(cMode, ml);

        LinearLayout np = new LinearLayout(this);
        np.setOrientation(LinearLayout.VERTICAL);
        npTitle = text("", fBold, 24, TEXT);
        np.addView(npTitle);
        npSub = text("", fMono, 10, DIM);
        npSub.setLetterSpacing(0.15f);
        npSub.setPadding(0, px(6), 0, 0);
        np.addView(npSub);
        bar.addView(np, new LinearLayout.LayoutParams(0, WRAP, 1f));

        // Pilihan layar penuh untuk ayat yang sedang diputar (juga memulai putaran bila belum ada).
        // Selalu berlabel dan menyala amber: ikon ⛶ saja mudah terlewat di layar sempit/emulator.
        cFull = chip("⛶  " + getString(R.string.quran_fullscreen), this::openFullScreen);
        cFull.setOn(true);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(WRAP, px(64));
        fl.rightMargin = px(12);
        bar.addView(cFull, fl);

        kPrev = new PlayKey(PlayKey.PREV, () -> QuranService.send(this, QuranService.ACTION_PREV));
        kPlay = new PlayKey(PlayKey.PLAY, this::togglePlay);
        kNext = new PlayKey(PlayKey.NEXT, () -> QuranService.send(this, QuranService.ACTION_NEXT));
        int kw = narrow ? 60 : 76;
        bar.addView(kPrev, new LinearLayout.LayoutParams(px(kw), px(64)));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(narrow ? 84 : 104), px(64));
        pl.leftMargin = px(8);
        pl.rightMargin = px(8);
        bar.addView(kPlay, pl);
        bar.addView(kNext, new LinearLayout.LayoutParams(px(kw), px(64)));
        return bar;
    }

    // ---------------------------------------------------------------- perilaku

    void open(int s, int a) {
        surah = s;
        header(QuranData.get(s));
        ayahAdapter.notifyDataSetChanged();
        surahAdapter.notifyDataSetChanged();
        followed = -1;
        refreshPlayer();
        // Sesudah refreshPlayer: invalidateViews() di sana membatalkan lompatan scroll. Bila refreshPlayer sudah
        // pindah ke surah yang sedang diputar, biarkan posisinya.
        if (surah == s) ayahList.setSelectionFromTop(a <= 1 ? 0 : a - 1 + offset(), 0);
    }

    void header(QuranData.Surah q) {
        hNo.setText(getString(R.string.quran_surah_no, q.no));
        hTitle.setText(q.latin.toUpperCase(Lang.locale()));
        String arti = arti(q), tempat = en ? q.tempatEn : q.tempat;
        hMeta.setText(((arti != null ? arti + "  ·  " : "") + ayatCount(q.count)
                + (tempat != null ? "  ·  " + tempat : "")).toUpperCase(Lang.locale()));
        hArab.setText(q.arab);
    }

    /** Saat murattal diputar, tap surah langsung memutarnya (satu ketukan sambil menyetir); selain itu hanya membuka. */
    void pickSurah(int s) {
        if (QuranService.playing && s != QuranService.surah) QuranService.play(this, s, 1);
        open(s, 1);
    }

    /** Surah yang tampil = surah pemutar: jeda/lanjut. Surah lain: putar dari awal. */
    void togglePlay() {
        if (QuranService.surah == surah) {
            QuranService.send(this, QuranService.ACTION_TOGGLE);
        } else {
            QuranService.play(this, surah, 1);
        }
    }

    /** Tombol UNDUH untuk surah yang tampil: UNDUH → persen saat berjalan → OFFLINE bila lengkap. */
    void refreshDownload() {
        have = QuranService.downloaded(this);
        int need = QuranData.count(surah);
        if (have[surah] >= need) {
            cDl.setLabel(getString(R.string.quran_offline));
            cDl.setOn(true);
        } else {
            cDl.setLabel(QuranService.dlSurah == surah
                    ? (QuranService.dlDone * 100 / Math.max(1, QuranService.dlTotal)) + "%"
                    : getString(R.string.quran_chip_download));
            cDl.setOn(false);
        }
    }

    /** Dipanggil saat status pemutar berubah: perbarui bar, sorot ayat, ikuti bacaan. */
    void refreshPlayer() {
        if (!QuranData.loaded()) return;
        int s = QuranService.surah, a = QuranService.ayah;
        QuranData.Surah q = QuranData.get(s);
        boolean audible = QuranService.active;
        String name = q.latin.toUpperCase(Lang.locale());
        npTitle.setText(audible
                ? name + (QuranService.bismillah ? "  ·  BASMALAH" : "  ·  " + a)
                : getString(R.string.quran_last, name, a));
        if (QuranService.missing) {
            npSub.setText(R.string.quran_audio_missing);
            npSub.setTextColor(AMBER);
        } else if (QuranService.buffering) {
            npSub.setText(R.string.quran_audio_buffering);
            npSub.setTextColor(AMBER);
        } else {
            npSub.setText(getString(R.string.quran_now_playing, QuranService.RECITER.toUpperCase(Lang.locale()), a, q.count));
            npSub.setTextColor(DIM);
        }
        kPlay.setPlaying(QuranService.playing);
        if (kPlayFs != null) kPlayFs.setPlaying(QuranService.playing);
        cFull.setOn(audible);
        if (fullScreen) refreshFullScreen();
        cMode.setLabel(QuranService.modeLabel(this));
        cMode.setOn(QuranService.mode != QuranService.MODE_CONTINUE || QuranService.stopAfter > 0);
        refreshDownload();

        // Harus SEBELUM setSelectionFromTop: invalidateViews() menyimpan posisi scroll saat ini
        // (rememberSyncState) dan akan membatalkan lompatan ke ayat yang sedang dibaca.
        ayahList.invalidateViews();
        surahList.invalidateViews();

        if (QuranService.playing) {
            // Ikuti pemutar hanya saat ia pindah surah (mode LANJUT, ⏮/⏭), supaya surah yang baru dibuka tidak
            // langsung ditimpa surah yang masih diputar.
            if (s != followedSurah) {
                followedSurah = s;
                if (s != surah) open(s, a);
            }
            if (s != surah) return;
            int g = QuranData.index(s, a);
            if (g != followed) {
                followed = g;
                int pos = QuranService.bismillah ? 0 : a - 1 + offset();
                int first = ayahList.getFirstVisiblePosition(), last = ayahList.getLastVisiblePosition();
                // Lompat hanya jika ayat yang dibaca tidak lagi terlihat utuh (tanpa animasi scroll).
                View v = ayahList.getChildAt(pos - first);
                boolean fully = v != null && v.getTop() >= 0 && v.getBottom() <= ayahList.getHeight();
                if (pos < first || pos > last || !fully) ayahList.setSelectionFromTop(pos, px(8));
            }
        }
    }

    int offset() { return QuranData.hasBismillah(surah) ? 1 : 0; }

    /** Nomor ayat untuk posisi daftar (baris basmalah dihitung sebagai ayat 1). */
    int ayahAt(int pos) { return Math.max(1, pos + 1 - offset()); }

    // ---------------------------------------------------------------- layar penuh

    /** Lapisan layar penuh: kepala surah, ayat Arab besar di tengah, Latin/terjemahan, dan tombol pemutar. */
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
        fsMeta = text("", fMonoBold, 13, AMBER);
        fsMeta.setLetterSpacing(0.2f);
        top.addView(fsMeta, new LinearLayout.LayoutParams(0, WRAP, 1f));
        Key close = chip("✕  " + getString(R.string.quran_close), this::closeFullScreen);
        top.addView(close, new LinearLayout.LayoutParams(WRAP, px(52)));
        fsRoot.addView(top);

        fsArab = new SweepTextView(this);
        fsArab.setTypeface(fArab);
        fsArab.setTextColor(TEXT);
        fsArab.setGravity(Gravity.CENTER);
        fsArab.setTextDirection(View.TEXT_DIRECTION_RTL);
        fsArab.setLineSpacing(0, 1.25f);
        fsArab.setIncludeFontPadding(true);
        fsRoot.addView(fsArab, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        fsLatin = new TextView(this);
        fsLatin.setTypeface(fSerif);
        fsLatin.setTextColor(AMBER & 0xCCFFFFFF);
        fsLatin.setGravity(Gravity.CENTER);
        fsLatin.setLineSpacing(0, 1.2f);
        fsRoot.addView(fsLatin, new LinearLayout.LayoutParams(MATCH, WRAP));

        fsIndo = new TextView(this);
        fsIndo.setTypeface(fSerif);
        fsIndo.setTextColor(SOFT);
        fsIndo.setGravity(Gravity.CENTER);
        fsIndo.setLineSpacing(0, 1.3f);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(MATCH, WRAP);
        il.topMargin = px(10);
        fsRoot.addView(fsIndo, il);

        LinearLayout controls = fsControls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        kPrevFs = new PlayKey(PlayKey.PREV, () -> QuranService.send(this, QuranService.ACTION_PREV));
        kPlayFs = new PlayKey(PlayKey.PLAY, this::togglePlayFs);
        kNextFs = new PlayKey(PlayKey.NEXT, () -> QuranService.send(this, QuranService.ACTION_NEXT));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(MATCH, px(72));
        cl.topMargin = px(16);
        controls.addView(kPrevFs, new LinearLayout.LayoutParams(px(92), px(72)));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(128), px(72));
        pl.leftMargin = px(10);
        pl.rightMargin = px(10);
        controls.addView(kPlayFs, pl);
        controls.addView(kNextFs, new LinearLayout.LayoutParams(px(92), px(72)));
        fsRoot.addView(controls, cl);
        return fsRoot;
    }

    /** Sentuhan apa pun di layar penuh memunculkan lagi tombol navigasi dan mengulang hitung mundurnya. */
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
        for (View v : new View[]{fsTop, fsControls}) {
            v.animate().alpha(0f).setDuration(350)
                    .withEndAction(() -> v.setVisibility(View.GONE)).start();
        }
        // Ruang kepala+tombol kini bebas: hitung ulang supaya ayat memakai seluruh layar.
        fsHandler.postDelayed(this::refreshFullScreen, 360);
    }

    /** Ketuk LAYAR PENUH: bila belum ada bacaan aktif, mulai putar surah yang tampil, lalu tampilkan ayatnya. */
    void openFullScreen() {
        if (!QuranData.loaded()) return;
        if (!QuranService.active) QuranService.play(this, surah, 1);
        showFullScreen();
    }

    /** Tombol putar di layar penuh selalu mengendalikan bacaan yang tampil di sana. */
    void togglePlayFs() {
        if (QuranService.active) QuranService.send(this, QuranService.ACTION_TOGGLE);
        else QuranService.play(this, QuranService.surah, QuranService.ayah);
    }

    void showFullScreen() {
        if (!QuranData.loaded()) return;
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

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("fullScreen", fullScreen);
    }

    /**
     * Isi layar penuh mengikuti ayat yang sedang diputar (termasuk basmalah), dan ukuran huruf
     * dihitung dari ukuran layar: Arab sebesar yang muat, Latin/terjemahan menyesuaikan sisanya,
     * jadi ayat pendek tampil sangat besar dan ayat panjang tetap terbaca utuh tanpa scroll.
     */
    void refreshFullScreen() {
        if (!QuranData.loaded() || fsRoot == null) return;
        int s = QuranService.surah, a = QuranService.ayah;
        QuranData.Surah q = QuranData.get(s);
        String ar, la, id;
        if (QuranService.bismillah) {
            ar = QuranData.BISMILLAH;
            la = "Bismillāhir-raḥmānir-raḥīm(i).";
            id = !en ? QuranData.BISMILLAH_ID : QuranData.en != null ? QuranData.BISMILLAH_EN : null;
            fsMeta.setText((q.latin + "  ·  BASMALAH").toUpperCase(Lang.locale()));
        } else {
            int g = QuranData.index(s, a);
            ar = QuranData.arab[g];
            la = QuranData.latin[g];
            id = translation(g);
            fsMeta.setText(String.format(Locale.US, "%s  ·  %d : %d", q.latin.toUpperCase(Lang.locale()), s, a));
        }
        fsArabText = ar;
        buildWordWeights(ar);
        fsWordIndex = -1;
        fsArab.setText(ar);
        highlightWord();
        fsLatin.setText(la);
        fsLatin.setVisibility(showLatin && la != null ? View.VISIBLE : View.GONE);
        fsIndo.setText(id);
        fsIndo.setVisibility(showIndo && id != null ? View.VISIBLE : View.GONE);
        if (kPlayFs != null) kPlayFs.setPlaying(QuranService.playing);
        fitFullScreen(ar, la, id);
    }

    /** Pecah ayat jadi kata-kata dan beri bobot lama baca: huruf dasar, syaddah/maddah, dan tanda waqaf. */
    /**
     * Bobot lama baca tiap gugus huruf mengikuti kaidah tajwid baku (satuan: harakat).
     * Huruf berharakat 1; mad thabi'i menambah 1 (total 2); mad bertanda maddah ±5;
     * ghunnah (nun/mim bertasydid, ikhfa, iqlab, idgham bighunnah) ±2; tasydid menambah 1;
     * qalqalah sukun sedikit lebih lama; tanda waqaf dan akhir ayat ada jeda napas.
     * Hamzah washal di tengah bacaan gugur. Total bobot dipetakan ke durasi file murotal,
     * jadi sapuan warna melambat di mad/ghunnah/waqaf dan cepat di huruf pendek.
     */
    void buildWordWeights(String ar) {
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
        fsWordStart = new int[bounds.size()];
        fsWordEnd = new int[bounds.size()];
        fsWordCum = new float[bounds.size()];
        float[] wordW = new float[bounds.size()];
        for (int k = 0; k < cl.size(); k++) wordW[cl.get(k)[2]] += cw[k];
        float acc = 0;
        for (int k = 0; k < bounds.size(); k++) {
            fsWordStart[k] = bounds.get(k)[0];
            fsWordEnd[k] = bounds.get(k)[1];
            acc += wordW[k];
            fsWordCum[k] = total > 0 ? acc / total : 1f;
        }
        // Bobot kumulatif per karakter, untuk memetakan posisi sapuan warna ke baris teks.
        fsCharCum = new float[n + 1];
        float cacc = 0;
        for (int k = 0; k < cl.size(); k++) {
            int st = cl.get(k)[0], en = cl.get(k)[1];
            float per = cw[k] / Math.max(1, en - st);
            for (int j = st; j < en; j++) { cacc += per; fsCharCum[j + 1] = total > 0 ? cacc / total : 1f; }
        }
        fsCharCum[n] = 1f;
        for (int j = 1; j <= n; j++) if (fsCharCum[j] == 0) fsCharCum[j] = fsCharCum[j - 1];
    }

    /**
     * Sapuan warna kanan ke kiri mengikuti murotal: bagian ayat yang sudah dibaca (dari kanan)
     * berwarna kuning, sisanya krem, batasnya bergerak mulus. Posisi diperkirakan dari bobot kata
     * terhadap durasi file audio per ayat — dekat dengan bacaan, bukan cap waktu persis.
     */
    void highlightWord() {
        if (fsArab == null) return;
        int dur = QuranService.durationMs(), pos = QuranService.positionMs();
        if (!QuranService.active || dur <= 0) {
            if (fsArab.sweepFrac != 0f) { fsArab.sweepFrac = 0f; fsArab.invalidate(); }
            fsLastPos = -1;
            return;
        }
        if (pos == fsLastPos) return;
        fsLastPos = pos;
        fsArab.sweepFrac = Math.max(0f, Math.min(1f, (pos - 150f) / Math.max(1f, dur - 450f)));
        fsArab.invalidate();
    }

    /** TextView ayat layar penuh dengan sapuan warna kanan-ke-kiri di atas teks dasar. */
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
                float clipLeft = right - fill * (right - left);   // terisi dari kanan ke kiri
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

    /** Hitung ukuran huruf layar penuh dari lebar/tinggi layar saat ini (dp), bukan angka mati. */
    void fitFullScreen(String ar, String la, String id) {
        float availW = Math.max(200, wDp - 56);                 // padding kiri-kanan 28+28
        // Saat tombol navigasi hilang, ruang kepala (52) + tombol (72+16) ikut dipakai ayat.
        float availH = Math.max(160, hDp - 36 - (fsControlsShown ? 140 : 0));
        boolean hasLatin = showLatin && la != null, hasIndo = showIndo && id != null;

        // Latin/terjemahan diukur apa adanya (bukan jatah tetap 30%), sisanya semua untuk Arab.
        float latinSp = 0, indoSp = 0, subH = 0;
        if (hasLatin) {
            latinSp = fitSp(la, fSerif, availW, availH * 0.16f, 12, Math.min(28, hDp * 0.055f), 1.2f);
            subH += measureHeightDp(la, fSerif, latinSp, availW, 1.2f);
        }
        if (hasIndo) {
            indoSp = fitSp(id, fSerif, availW, availH * 0.24f, 13, Math.min(32, hDp * 0.062f), 1.3f);
            subH += measureHeightDp(id, fSerif, indoSp, availW, 1.3f) + 10;
        }
        float arabH = Math.max(80, availH - subH);
        float arabSp = fitSp(ar, fArab, availW, arabH, 15,
                Math.min(190, Math.min(wDp, hDp) * 0.32f), 1.25f);
        fsArab.setTextSize(TypedValue.COMPLEX_UNIT_SP, arabSp);
        if (hasLatin) fsLatin.setTextSize(TypedValue.COMPLEX_UNIT_SP, latinSp);
        if (hasIndo) fsIndo.setTextSize(TypedValue.COMPLEX_UNIT_SP, indoSp);
    }

    /** Tinggi teks (dp) pada ukuran huruf tertentu bila dibungkus selebar kotak. */
    float measureHeightDp(String text, Typeface tf, float spSize, float wDpBox, float spacing) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(tf);
        paint.setTextSize(spSize * sp);
        StaticLayout layout = new StaticLayout(text, paint, Math.max(1, px(wDpBox)),
                Layout.Alignment.ALIGN_CENTER, spacing, 0, true);
        return layout.getHeight() / dp;
    }

    /** Ukuran huruf (sp) terbesar antara min dan max yang teksnya muat dalam kotak w×h dp. */
    float fitSp(String text, Typeface tf, float wDpBox, float hDpBox, float min, float max, float spacing) {
        if (text == null || text.isEmpty() || max <= min) return min;
        int widthPx = Math.max(1, px(wDpBox));
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(tf);
        float lo = min, hi = max;
        for (int i = 0; i < 18; i++) {
            float mid = (lo + hi) / 2f;
            paint.setTextSize(mid * sp);
            StaticLayout layout = new StaticLayout(text, paint, widthPx,
                    Layout.Alignment.ALIGN_CENTER, spacing, 0, true);
            if (layout.getHeight() <= hDpBox * dp) lo = mid;
            else hi = mid;
        }
        return lo;
    }

    // ---------------------------------------------------------------- mode pemutaran

    static final int[] TIMES = {2, 3, 5, 7, 0}; // 0 = terus

    /** Pilihan pemutaran: mode, berapa kali diulang, dan surah terakhir. Berlaku langsung, juga di tengah bacaan. */
    void showModeDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(24), px(4), px(24), px(8));
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            box.removeAllViews();
            int m = QuranService.mode, r = QuranService.repeat, st = QuranService.stopAfter;
            box.addView(caption(getString(R.string.quran_after)));
            String[] names = {getString(R.string.quran_mode_continue), getString(R.string.quran_mode_repeat_ayah),
                    getString(R.string.quran_mode_repeat_surah)};
            int[] modes = {QuranService.MODE_CONTINUE, QuranService.MODE_REPEAT_AYAH, QuranService.MODE_REPEAT_SURAH};
            Key[] mc = new Key[3];
            for (int i = 0; i < 3; i++) {
                final int v = modes[i];
                mc[i] = chip(names[i], () -> { QuranService.setMode(this, v, r, st); fill[0].run(); });
                mc[i].setOn(m == v);
            }
            box.addView(chipRow(mc));
            if (m != QuranService.MODE_CONTINUE) {
                box.addView(caption(getString(R.string.quran_times)));
                Key[] tc = new Key[TIMES.length];
                for (int i = 0; i < TIMES.length; i++) {
                    final int v = TIMES[i];
                    tc[i] = chip(v == 0 ? getString(R.string.quran_forever) : v + "×", () -> { QuranService.setMode(this, m, v, st); fill[0].run(); });
                    tc[i].setOn(r == v);
                }
                box.addView(chipRow(tc));
            }
            box.addView(caption(getString(R.string.quran_stop_after)));
            int here = QuranService.active ? QuranService.surah : surah;
            Key none = chip(getString(R.string.quran_stop_never), () -> { QuranService.setMode(this, m, r, 0); fill[0].run(); });
            none.setOn(st == 0);
            Key thisOne = chip(getString(R.string.quran_this_surah), () -> { QuranService.setMode(this, m, r, here); fill[0].run(); });
            thisOne.setOn(st != 0 && st == here);
            Key pick = chip(st != 0 && st != here
                    ? getString(R.string.quran_until, QuranService.surahName(st).toUpperCase(Lang.locale()))
                    : getString(R.string.quran_pick_surah), () -> pickStopSurah(fill[0]));
            pick.setOn(st != 0 && st != here);
            box.addView(chipRow(new Key[]{none, thisOne, pick}));
            box.addView(hint(modeHint()));
        };
        fill[0].run();
        SettingsActivity.showDark(new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.quran_mode_title)
                .setView(box)
                .setPositiveButton(R.string.quran_mode_done, null));
    }

    /** Penjelasan pilihan saat ini, dalam satu kalimat. */
    String modeHint() {
        int m = QuranService.mode, r = QuranService.repeat, st = QuranService.stopAfter;
        String end = st > 0 ? getString(R.string.quran_hint_end_stop, QuranService.surahName(st))
                : getString(R.string.quran_hint_end_all);
        if (m == QuranService.MODE_REPEAT_AYAH) {
            return r == 0 ? getString(R.string.quran_hint_ayah_forever)
                    : getResources().getQuantityString(R.plurals.quran_hint_ayah_times, r, r, end);
        }
        if (m == QuranService.MODE_REPEAT_SURAH) {
            return r == 0 ? getString(R.string.quran_hint_surah_forever)
                    : getResources().getQuantityString(R.plurals.quran_hint_surah_times, r, r, end);
        }
        return getString(R.string.quran_hint_continue, end);
    }

    void pickStopSurah(Runnable then) {
        String[] names = new String[QuranData.SURAH_COUNT];
        for (int i = 0; i < names.length; i++) {
            names[i] = String.format(Locale.US, "%03d  %s", i + 1, QuranService.surahName(i + 1));
        }
        SettingsActivity.showDark(new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.quran_stop_title)
                .setItems(names, (d, w) -> {
                    QuranService.setMode(this, QuranService.mode, QuranService.repeat, w + 1);
                    then.run();
                })
                .setNegativeButton(R.string.common_cancel, null));
    }

    TextView caption(String s) {
        TextView t = text(s, fMonoBold, 11, DIM);
        t.setLetterSpacing(0.2f);
        t.setPadding(0, px(20), 0, px(10));
        return t;
    }

    TextView hint(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTypeface(fSerif);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTextColor(SOFT);
        t.setLineSpacing(0, 1.2f);
        t.setPadding(0, px(18), 0, 0);
        return t;
    }

    /** Tombol pilihan kecil: menyala = aksen, mati = panel bergaris dengan teks redup. */
    Key chip(String label, Runnable click) {
        return new Key(this, fMonoBold, label, false, click).textSp(11).off(PANEL, DIM);
    }

    LinearLayout chipRow(Key[] chips) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < chips.length; i++) {
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(WRAP, px(48));
            if (i > 0) l.leftMargin = px(8);
            row.addView(chips[i], l);
        }
        return row;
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
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    View rule() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        return v;
    }

    ListView list() {
        ListView l = new ListView(this);
        l.setDivider(new ColorDrawable(LINE));
        l.setDividerHeight(px(1));
        l.setSelector(new ColorDrawable(0));
        l.setOverScrollMode(View.OVER_SCROLL_NEVER);
        l.setVerticalScrollBarEnabled(false);
        return l;
    }

    int px(float v) { return Math.round(v * dp); }

    float sp(float v) { return v * sp; }

    // ---------------------------------------------------------------- views

    /** Baris surah, digambar sendiri. */
    class SurahRow extends View {
        int no;
        final TextPaint num = new TextPaint(Paint.ANTI_ALIAS_FLAG), name = new TextPaint(Paint.ANTI_ALIAS_FLAG),
                meta = new TextPaint(Paint.ANTI_ALIAS_FLAG), arab = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        final Paint fill = new Paint();
        boolean down;

        final String offline = getString(R.string.quran_offline);

        SurahRow() {
            super(QuranActivity.this);
            num.setTypeface(fMono);
            num.setTextSize(sp(11));
            num.setLetterSpacing(0.1f);
            name.setTypeface(fBold);
            name.setTextSize(sp(22));
            name.setLetterSpacing(0.03f);
            meta.setTypeface(fMono);
            meta.setTextSize(sp(9));
            meta.setLetterSpacing(0.12f);
            arab.setTypeface(fArab);
            arab.setTextSize(sp(22));
            arab.setTextAlign(Paint.Align.RIGHT);
            setLayoutParams(new AbsListView.LayoutParams(MATCH, px(72)));
        }

        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            if (isPressed() != down) { down = isPressed(); invalidate(); }
        }

        @Override protected void onDraw(Canvas c) {
            if (!QuranData.loaded()) return;
            QuranData.Surah q = QuranData.get(no);
            int w = getWidth(), h = getHeight();
            boolean sel = no == surah, live = QuranService.active && QuranService.surah == no;
            if (down) {
                fill.setColor(AMBER);
                c.drawRect(0, 0, w, h, fill);
            } else if (sel) {
                fill.setColor(PANEL);
                c.drawRect(0, 0, w, h, fill);
                fill.setColor(AMBER);
                c.drawRect(0, 0, px(4), h, fill);
            }
            int ink = down ? INK : TEXT;
            num.setColor(down ? INK : sel ? AMBER : DIM);
            c.drawText(String.format(Locale.US, "%03d", no), px(24), px(42), num);
            float x = px(70);
            // Baris sempit: nama Arab disembunyikan supaya nama Latin tidak terpotong (tetap ada di kepala surah).
            float aw = 0;
            if (w >= px(280)) {
                arab.setColor(down ? INK : sel ? TEXT : DIM);
                aw = arab.measureText(q.arab);
                c.drawText(q.arab, w - px(20), px(44), arab);
            }
            name.setColor(ink);
            float avail = w - x - aw - px(36);
            CharSequence n = TextUtils.ellipsize(q.latin.toUpperCase(Lang.locale()), name, avail, TextUtils.TruncateAt.END);
            c.drawText(n, 0, n.length(), x, px(36), name);
            meta.setColor(down ? INK : live ? AMBER : DIM);
            String arti = arti(q);
            String m = (live ? "▶ " : "") + ((arti != null ? arti + " · " : "") + ayatCount(q.count)).toUpperCase(Lang.locale())
                    + (have[no] >= q.count ? " · " + offline : "");
            CharSequence mm = TextUtils.ellipsize(m, meta, avail, TextUtils.TruncateAt.END);
            c.drawText(mm, 0, mm.length(), x, px(56), meta);
        }
    }

    class SurahAdapter extends BaseAdapter {
        @Override public int getCount() { return QuranData.loaded() ? QuranData.SURAH_COUNT : 0; }
        @Override public Object getItem(int i) { return i + 1; }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View v, ViewGroup parent) {
            SurahRow r = v instanceof SurahRow ? (SurahRow) v : new SurahRow();
            r.no = i + 1;
            r.invalidate();
            return r;
        }
    }

    /** Satu ayat: nomor, teks Arab (kanan), Latin & terjemahan. Ayat yang dibaca diberi garis amber. */
    class AyahRow extends LinearLayout {
        final TextView num, live, arab, latin, indo;
        final Paint bar = new Paint();
        boolean active;

        AyahRow() {
            super(QuranActivity.this);
            setOrientation(VERTICAL);
            setPadding(px(28), px(18), px(28), px(22));
            setWillNotDraw(false);
            LinearLayout top = new LinearLayout(QuranActivity.this);
            top.setOrientation(HORIZONTAL);
            num = text("", fMonoBold, 11, AMBER);
            num.setLetterSpacing(0.15f);
            top.addView(num, new LayoutParams(0, WRAP, 1f));
            live = text(getString(R.string.quran_reading), fMonoBold, 10, AMBER);
            live.setLetterSpacing(0.2f);
            top.addView(live);
            addView(top);

            arab = new TextView(QuranActivity.this);
            arab.setTypeface(fArab);
            arab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
            arab.setTextColor(TEXT);
            // RIGHT, bukan END: dengan arah teks RTL, END justru berarti kiri.
            arab.setGravity(Gravity.RIGHT);
            arab.setTextDirection(TEXT_DIRECTION_RTL);
            arab.setLineSpacing(0, 1.25f);
            LayoutParams lp = new LayoutParams(MATCH, WRAP);
            lp.topMargin = px(6);
            addView(arab, lp);

            latin = new TextView(QuranActivity.this);
            latin.setTypeface(fSerif);
            latin.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            latin.setTextColor(AMBER & 0xCCFFFFFF);
            latin.setLineSpacing(0, 1.2f);
            LayoutParams ll = new LayoutParams(MATCH, WRAP);
            ll.topMargin = px(12);
            addView(latin, ll);

            indo = new TextView(QuranActivity.this);
            indo.setTypeface(fSerif);
            indo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            indo.setTextColor(SOFT);
            indo.setLineSpacing(0, 1.3f);
            LayoutParams il = new LayoutParams(MATCH, WRAP);
            il.topMargin = px(10);
            addView(indo, il);
            setLayoutParams(new AbsListView.LayoutParams(MATCH, WRAP));
        }

        void bind(String n, String ar, String la, String id, boolean act, boolean center) {
            num.setText(n);
            arab.setText(ar);
            arab.setGravity(center ? Gravity.CENTER_HORIZONTAL : Gravity.RIGHT);
            latin.setText(la);
            latin.setVisibility(showLatin && la != null ? VISIBLE : GONE);
            indo.setText(id);
            indo.setVisibility(showIndo && id != null ? VISIBLE : GONE);
            indo.setGravity(center ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            active = act;
            live.setVisibility(act ? VISIBLE : GONE);
            setBackgroundColor(act ? ACTIVE : 0);
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            if (active) {
                bar.setColor(AMBER);
                c.drawRect(0, 0, px(4), getHeight(), bar);
            }
        }
    }

    class AyahAdapter extends BaseAdapter {
        @Override public int getCount() {
            return QuranData.loaded() ? QuranData.count(surah) + offset() : 0;
        }
        @Override public Object getItem(int i) { return i; }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int pos, View v, ViewGroup parent) {
            AyahRow r = v instanceof AyahRow ? (AyahRow) v : new AyahRow();
            boolean live = QuranService.active && QuranService.surah == surah;
            if (pos < offset()) {
                r.bind("BASMALAH", QuranData.BISMILLAH, "Bismillāhir-raḥmānir-raḥīm(i).",
                        !en ? QuranData.BISMILLAH_ID : QuranData.en != null ? QuranData.BISMILLAH_EN : null,
                        live && QuranService.bismillah, true);
            } else {
                int a = pos + 1 - offset(), g = QuranData.index(surah, a);
                r.bind(String.format(Locale.US, "%d : %d", surah, a), QuranData.arab[g], QuranData.latin[g],
                        translation(g), live && !QuranService.bismillah && QuranService.ayah == a, false);
            }
            return r;
        }
    }

    /** Tombol pemutar dengan ikon yang digambar (tanpa font ikon). */
    class PlayKey extends View {
        static final int PREV = 0, PLAY = 1, NEXT = 2;
        final int kind;
        boolean playing, down;
        final Paint fill = new Paint(), ink = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();

        PlayKey(int kind, Runnable click) {
            super(QuranActivity.this);
            this.kind = kind;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(px(1));
            stroke.setColor(LINE);
            setClickable(true);
            setOnClickListener(v -> click.run());
        }

        void setPlaying(boolean p) {
            if (p != playing) { playing = p; invalidate(); }
        }

        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            if (isPressed() != down) { down = isPressed(); invalidate(); }
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            boolean main = kind == PLAY;
            Theme.panel(c, fill, stroke, w, h, down ? TEXT : main ? AMBER : BG, !down && !main);
            ink.setColor(down || main ? INK : TEXT);
            float cx = w / 2f, cy = h / 2f, r = px(main ? 13 : 10);
            path.rewind();
            if (main && playing) {
                c.drawRect(cx - r * 0.8f, cy - r, cx - r * 0.25f, cy + r, ink);
                c.drawRect(cx + r * 0.25f, cy - r, cx + r * 0.8f, cy + r, ink);
                return;
            }
            if (main) {
                path.moveTo(cx - r * 0.7f, cy - r);
                path.lineTo(cx + r, cy);
                path.lineTo(cx - r * 0.7f, cy + r);
            } else {
                float d = kind == NEXT ? 1 : -1;
                path.moveTo(cx - d * r * 0.9f, cy - r);
                path.lineTo(cx + d * r * 0.5f, cy);
                path.lineTo(cx - d * r * 0.9f, cy + r);
                path.close();
                float bx = cx + d * r * 0.55f;
                c.drawRect(Math.min(bx, bx + d * px(3)), cy - r, Math.max(bx, bx + d * px(3)), cy + r, ink);
            }
            path.close();
            c.drawPath(path, ink);
        }
    }
}
