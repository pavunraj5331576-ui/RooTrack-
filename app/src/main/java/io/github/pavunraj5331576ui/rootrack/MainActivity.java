package io.github.pavunraj5331576ui.rootrack;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.animation.ValueAnimator;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.animation.DecelerateInterpolator;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Expense Tracker - a fully offline Android app.
 * Data is stored in a local SQLite database inside the app's private
 * storage. CSV backups can be exported to Download/ExpenseTracker.
 */
public class MainActivity extends Activity {

    // ------------------------------------------------------------ data models
    static class Category {
        long id;
        String name;
        String emoji;
        int color;
        double budget;
    }

    static class Txn {
        long id;
        long dateMillis;
        double amount;
        long categoryId;
        String notes;
    }

    // --------------------------------------------------------------- database
    static class Db extends SQLiteOpenHelper {
        Db(Context context) {
            super(context, "expense_tracker.db", null, 2);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE categories("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "name TEXT NOT NULL UNIQUE,"
                    + "emoji TEXT NOT NULL DEFAULT '🏷️',"
                    + "color INTEGER NOT NULL DEFAULT -8355712,"
                    + "monthly_budget REAL NOT NULL DEFAULT 0)");
            db.execSQL("CREATE TABLE transactions("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "date INTEGER NOT NULL,"
                    + "amount REAL NOT NULL,"
                    + "category_id INTEGER NOT NULL,"
                    + "notes TEXT NOT NULL DEFAULT '')");
            db.execSQL("CREATE TABLE day_notes("
                    + "day TEXT PRIMARY KEY,"
                    + "note TEXT NOT NULL)");
            db.execSQL("CREATE TABLE category_keywords("
                    + "keyword TEXT PRIMARY KEY,"
                    + "category_id INTEGER NOT NULL)");
            Object[][] seed = {
                    {"Bus Fare", "🚌", 0xFF00897B, 0.0},
                    {"Food & Others", "🍔", 0xFFFB8C00, 0.0},
                    {"Petrol/Transport", "⛽", 0xFF3949AB, 0.0},
                    {"College/Academic", "🎓", 0xFF8E24AA, 0.0},
                    {"Clothing/Personal", "👕", 0xFFD81B60, 0.0},
                    {"Special/One-Time", "⭐", 0xFF43A047, 0.0},
            };
            for (Object[] row : seed) {
                ContentValues v = new ContentValues();
                v.put("name", (String) row[0]);
                v.put("emoji", (String) row[1]);
                v.put("color", (Integer) row[2]);
                v.put("monthly_budget", (Double) row[3]);
                db.insert("categories", null, v);
            }
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            if (oldVersion < 2) {
                db.execSQL("CREATE TABLE IF NOT EXISTS day_notes("
                        + "day TEXT PRIMARY KEY, note TEXT NOT NULL)");
            }
        }
    }

    private Db dbHelper;
    private List<Category> categories = new ArrayList<>();
    private List<Txn> transactions = new ArrayList<>();
    private Map<String, Long> learnedKeywords = new HashMap<>();
    private Map<String, String> dayNotes = new HashMap<>(); // yyyy-MM-dd -> note

    private int currentTab = 0; // 0 Home, 1 History, 2 Ask AI, 3 Settings
    private int viewedYear = -1;
    private int viewedMonth = -1; // 0-11, month shown on Home/Calendar
    private boolean historyCalendar = false;
    private long selectedDayMillis = -1;
    private ScrollView mainScroll;
    private View dayCardView;
    private boolean scrollToDayCard = false;
    private boolean countUpDone = false;
    private String searchQuery = "";
    private long filterCategoryId = 0; // 0 = all
    private LinearLayout contentRoot;
    private TextView headerTotal;
    private TextView headerSubtitle;
    private final List<Button> tabButtons = new ArrayList<>();

    private static final int REQUEST_IMPORT_CSV = 42;
    private static final int REQUEST_PICK_VAULT = 43;

    // Obsidian-style vault storage: when vaultUri is set, the source of
    // truth is a JSON file (plus a readable CSV mirror) inside a folder
    // the user picked on their phone, instead of the app's private DB.
    private Uri vaultUri = null;
    private String vaultName = "";
    private boolean vaultFileCorrupt = false;
    private boolean restoreMode = false;
    private double overallBudget = 0; // 0 = use sum of category budgets
    private boolean budgetsEnabled = false;

    // ---------------------------------------------------------------- palette
    private boolean dark;
    private boolean glass;
    private String uiStyle = "glass"; // glass | classic | aurora
    private String fontKey = "rounded";
    private Typeface appTypeface;
    private Typeface appTypefaceBold;

    private boolean aurora() { return "aurora".equals(uiStyle); }

    private static final String[][] FONTS = {
            {"rounded", "RooTrack Rounded", "fonts/nunito.ttf"},
            {"jakarta", "Plus Jakarta Sans", "fonts/jakarta.ttf"},
            {"poppins", "Poppins", "fonts/poppins.ttf"},
            {"manrope", "Manrope", "fonts/manrope.ttf"},
            {"outfit", "Outfit", "fonts/outfit.ttf"},
            {"sora", "Sora", "fonts/sora.ttf"},
            {"dmsans", "DM Sans", "fonts/dmsans.ttf"},
            {"spacegrotesk", "Space Grotesk", "fonts/spacegrotesk.ttf"},
            {"inter", "Inter", "fonts/inter.ttf"},
    };

    private Typeface loadFont(String key, boolean bold) {
        for (String[] font : FONTS) {
            if (font[0].equals(key)) {
                try {
                    Typeface base = Typeface.createFromAsset(getAssets(), font[2]);
                    return bold ? Typeface.create(base, Typeface.BOLD) : base;
                } catch (Exception e) {
                    break;
                }
            }
        }
        return bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
    }

    private int bg() {
        if (aurora()) return 0xFF050B14;
        if (glass) return dark ? 0xFF07181F : 0xFFDFF3EE;
        return dark ? 0xFF0B1220 : 0xFFF5F7FA;
    }
    private int card() {
        if (aurora()) return 0xCC0B1B2E;
        if (glass) return dark ? 0x8C1B2A3F : 0xB8FFFFFF;
        return dark ? 0xFF151E2E : 0xFFFFFFFF;
    }
    private int text() { return (dark || aurora()) ? 0xFFF3F6FA : 0xFF111827; }
    private int subText() { return (dark || aurora()) ? 0xFF9FB0C3 : 0xFF667085; }
    private int primary() { return aurora() ? 0xFF2DD4BF : 0xFF0B7A6E; }
    private int border() {
        if (aurora()) return 0x662DD4BF;
        if (glass) return dark ? 0x59FFFFFF : 0xD9FFFFFF;
        return dark ? 0xFF24334A : 0xFFE4EAF2;
    }
    private int track() {
        if (aurora()) return 0x401E3A4C;
        if (glass) return dark ? 0x4022314A : 0x73FFFFFF;
        return dark ? 0xFF22314A : 0xFFE8EEF4;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dbHelper = new Db(this);
        dark = computeDark();
        if (savedInstanceState != null) {
            currentTab = savedInstanceState.getInt("tab", 0);
        }
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        uiStyle = prefs.getString("ui_style",
                prefs.getBoolean("liquid_glass", true) ? "glass" : "classic");
        glass = "glass".equals(uiStyle);
        budgetsEnabled = prefs.getBoolean("budgets_enabled", false);
        appTypeface = Typeface.DEFAULT;
        appTypefaceBold = Typeface.DEFAULT_BOLD;
        String savedVault = prefs.getString("vault_uri", null);
        if (savedVault != null) {
            vaultUri = Uri.parse(savedVault);
            vaultName = prefs.getString("vault_name", "chosen folder");
        }
        try {
            buildShell();
            reload();
            maybeShowCreatorIntro();
        } catch (Throwable e) {
            // Never fail to open: show the error on screen instead of
            // crashing, so it can be reported and fixed.
            showCrashScreen(e);
        }
    }

    /**
     * Obsidian-style first-run setup: ask where RooTrack should store
     * all data. Choosing a folder means the data lives in plain files
     * the user controls, so after updating or reinstalling the app they
     * can select the same folder and get everything back.
     */
    private void maybeShowCreatorIntro() {
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        if (prefs.getBoolean("creator_intro_seen", false)) {
            maybeShowStorageSetup();
            return;
        }
        showCreatorIntro(() -> {
            prefs.edit().putBoolean("creator_intro_seen", true).apply();
            maybeShowStorageSetup();
        });
    }

    private void showCreatorIntro(Runnable onDone) {
        String intro = "Know Where Your Money Goes\n\n"
                + "Hi, I'm Pavunraj.\n\n"
                + "I tracked my expenses in a notes app to understand where "
                + "my money was going. It worked for a while, but notes got "
                + "complicated. I wanted something organized and fully under "
                + "my control.\n\n"
                + "So I built RooTrack.\n\n"
                + "Your expenses stay on your phone, in your own folder. "
                + "Privacy and ownership first.\n\n"
                + "No accounts. No cloud. No ads. No tracking.\n\n"
                + "Free. Open source. Built with care.\n\n"
                + "Your money. Your data. Your storage. Your control.\n\n"
                + "— Pavunraj, Creator of RooTrack";
        new AlertDialog.Builder(this)
                .setTitle("Meet RooTrack")
                .setMessage(intro)
                .setCancelable(false)
                .setPositiveButton("Get Started", (dialog, which) -> {
                    if (onDone != null) onDone.run();
                })
                .show();
    }

    private void maybeShowStorageSetup() {
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        if (prefs.getBoolean("storage_setup_done", false)) return;
        if (vaultUri != null) {
            prefs.edit().putBoolean("storage_setup_done", true).apply();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Welcome to RooTrack")
                .setMessage("New here? Create a folder.\n"
                        + "Reinstalled? Restore your old folder.")
                .setCancelable(false)
                .setPositiveButton("📁 Create new", (dialog, which) -> {
                    restoreMode = false;
                    pickVaultFolder();
                })
                .setNeutralButton("♻️ Restore existing", (dialog, which) -> {
                    restoreMode = true;
                    pickVaultFolder();
                })
                .show();
    }

    private void pickVaultFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, REQUEST_PICK_VAULT);
    }

    private boolean vaultFileExistsIn(Uri treeUri, String name) {
        try {
            String treeId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri childrenUri = DocumentsContract
                    .buildChildDocumentsUriUsingTree(treeUri, treeId);
            Cursor cursor = getContentResolver().query(childrenUri,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null);
            if (cursor == null) return false;
            boolean found = false;
            while (cursor.moveToNext()) {
                if (name.equals(cursor.getString(0))) {
                    found = true;
                    break;
                }
            }
            cursor.close();
            return found;
        } catch (Exception e) {
            return false;
        }
    }

    private void showCrashScreen(Throwable error) {
        ScrollView scroll = new ScrollView(this);
        TextView message = new TextView(this);
        message.setPadding(dp(20), dp(20), dp(20), dp(20));
        message.setTextSize(15);
        StringBuilder trace = new StringBuilder();
        trace.append("Expense Tracker hit a problem opening.\n\n")
                .append("Please screenshot this and send it to Muse:\n\n")
                .append(error.toString()).append("\n\n");
        for (StackTraceElement element : error.getStackTrace()) {
            trace.append(element.toString()).append('\n');
            if (trace.length() > 3000) break;
        }
        message.setText(trace.toString());
        scroll.addView(message);
        setContentView(scroll);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("tab", currentTab);
    }

    @Override
    public void onBackPressed() {
        if (currentTab != 0) {
            currentTab = 0;
            render();
        } else {
            super.onBackPressed();
        }
    }

    private boolean computeDark() {
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        String mode = prefs.getString("theme", "system");
        if ("dark".equals(mode)) return true;
        if ("light".equals(mode)) return false;
        int night = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------- data access
    private void reload() {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        categories = new ArrayList<>();
        Cursor c = db.query("categories", null, null, null, null, null, "id ASC");
        while (c.moveToNext()) {
            Category cat = new Category();
            cat.id = c.getLong(c.getColumnIndexOrThrow("id"));
            cat.name = c.getString(c.getColumnIndexOrThrow("name"));
            cat.emoji = c.getString(c.getColumnIndexOrThrow("emoji"));
            cat.color = c.getInt(c.getColumnIndexOrThrow("color"));
            cat.budget = c.getDouble(c.getColumnIndexOrThrow("monthly_budget"));
            categories.add(cat);
        }
        c.close();

        transactions = new ArrayList<>();
        Cursor t = db.query("transactions", null, null, null, null, null,
                "date DESC, id DESC");
        while (t.moveToNext()) {
            Txn txn = new Txn();
            txn.id = t.getLong(t.getColumnIndexOrThrow("id"));
            txn.dateMillis = t.getLong(t.getColumnIndexOrThrow("date"));
            txn.amount = t.getDouble(t.getColumnIndexOrThrow("amount"));
            txn.categoryId = t.getLong(t.getColumnIndexOrThrow("category_id"));
            txn.notes = t.getString(t.getColumnIndexOrThrow("notes"));
            transactions.add(txn);
        }
        t.close();

        learnedKeywords = new HashMap<>();
        Cursor k = db.query("category_keywords", null, null, null, null, null, null);
        while (k.moveToNext()) {
            learnedKeywords.put(
                    k.getString(k.getColumnIndexOrThrow("keyword")),
                    k.getLong(k.getColumnIndexOrThrow("category_id")));
        }
        k.close();

        dayNotes = new HashMap<>();
        Cursor dn = db.query("day_notes", null, null, null, null, null, null);
        while (dn.moveToNext()) {
            dayNotes.put(dn.getString(dn.getColumnIndexOrThrow("day")),
                    dn.getString(dn.getColumnIndexOrThrow("note")));
        }
        dn.close();

        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        overallBudget = prefs.getFloat("overall_budget", 0f);
        if (vaultUri != null) {
            vaultFileCorrupt = false;
            if (!loadFromVault() && !vaultFileCorrupt) {
                // No vault file yet: write the current data into the
                // folder so it becomes the vault's starting point.
                // (A corrupt file is never overwritten automatically.)
                writeToVault();
            }
            Collections.sort(transactions, (a, b) -> {
                int byDate = Long.compare(b.dateMillis, a.dateMillis);
                return byDate != 0 ? byDate : Long.compare(b.id, a.id);
            });
        }
        if (consolidateDuplicates()) persist();
        render();
    }

    /**
     * Saves the current in-memory data to whichever storage is active:
     * the vault folder (JSON + CSV files) or the internal SQLite DB.
     * Every mutation goes through here so the two never drift apart.
     */
    private void persist() {
        // Always mirror to the internal DB first (day notes included),
        // so SQLite is never a stale copy if the vault folder later
        // becomes unreadable. Then write the vault folder.
        persistToInternal();
        if (vaultUri != null) {
            writeToVault();
        }
    }

    /** Writes current data into the internal DB (also used as a safe
     *  bridge when switching vault folders, so nothing is lost). */
    private void persistToInternal() {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("transactions", null, null);
            db.delete("categories", null, null);
            db.delete("category_keywords", null, null);
            db.delete("day_notes", null, null);
            for (Category cat : categories) {
                ContentValues v = new ContentValues();
                v.put("id", cat.id);
                v.put("name", cat.name);
                v.put("emoji", cat.emoji);
                v.put("color", cat.color);
                v.put("monthly_budget", cat.budget);
                db.insert("categories", null, v);
            }
            for (Txn t : transactions) {
                ContentValues v = new ContentValues();
                v.put("id", t.id);
                v.put("date", t.dateMillis);
                v.put("amount", t.amount);
                v.put("category_id", t.categoryId);
                v.put("notes", t.notes);
                db.insert("transactions", null, v);
            }
            for (Map.Entry<String, Long> entry : learnedKeywords.entrySet()) {
                ContentValues v = new ContentValues();
                v.put("keyword", entry.getKey());
                v.put("category_id", entry.getValue());
                db.insert("category_keywords", null, v);
            }
            for (Map.Entry<String, String> entry : dayNotes.entrySet()) {
                ContentValues v = new ContentValues();
                v.put("day", entry.getKey());
                v.put("note", entry.getValue());
                db.insert("day_notes", null, v);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        getSharedPreferences("settings", MODE_PRIVATE).edit()
                .putFloat("overall_budget", (float) overallBudget).apply();
    }

    private long nextId(boolean forCategory) {
        long max = 0;
        if (forCategory) {
            for (Category cat : categories) max = Math.max(max, cat.id);
        } else {
            for (Txn t : transactions) max = Math.max(max, t.id);
        }
        return max + 1;
    }

    // ------------------------------------------------- vault (folder) storage
    private static final String VAULT_JSON = "expense_tracker_data.json";
    private static final String VAULT_BACKUP = "expense_tracker_data.backup.json";
    private static final String VAULT_CSV = "expenses.csv";

    /** Finds a file by name inside the vault folder, or null if it is
     *  truly not there. Throws if the folder cannot be read at all
     *  (permission revoked, folder moved), so callers never mistake
     *  "unreadable" for "no file yet" and overwrite the vault. */
    private Uri findVaultFile(String name) throws Exception {
        String treeId = DocumentsContract.getTreeDocumentId(vaultUri);
        Uri childrenUri = DocumentsContract
                .buildChildDocumentsUriUsingTree(vaultUri, treeId);
        Cursor cursor = getContentResolver().query(childrenUri,
                new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                null, null, null);
        if (cursor == null) {
            throw new IllegalStateException("Cannot read vault folder");
        }
        try {
            while (cursor.moveToNext()) {
                if (name.equals(cursor.getString(1))) {
                    return DocumentsContract.buildDocumentUriUsingTree(
                            vaultUri, cursor.getString(0));
                }
            }
            return null;
        } finally {
            cursor.close();
        }
    }

    private Uri createVaultFile(String name, String mimeType) throws Exception {
        String treeId = DocumentsContract.getTreeDocumentId(vaultUri);
        Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(vaultUri, treeId);
        return DocumentsContract.createDocument(
                getContentResolver(), parentUri, mimeType, name);
    }

    private void writeVaultFile(String name, String mimeType, String content)
            throws Exception {
        Uri uri = findVaultFile(name);
        if (uri == null) uri = createVaultFile(name, mimeType);
        if (uri == null) throw new IllegalStateException("Cannot create " + name);
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IllegalStateException("Cannot write " + name);
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    private String readVaultFile(String name) throws Exception {
        Uri uri = findVaultFile(name);
        if (uri == null) return null;
        InputStream raw = getContentResolver().openInputStream(uri);
        if (raw == null) throw new IllegalStateException("Cannot read " + name);
        try (InputStream in = raw;
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder content = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line).append('\n');
            }
            return content.toString();
        }
    }

    /** Writes JSON (the real data) + CSV (human-readable mirror) to the vault. */
    private void writeToVault() {
        if (vaultFileCorrupt) {
            // The vault file could not be read (permission revoked,
            // folder moved, file damaged). Never overwrite it with
            // in-memory data: the change is already mirrored in the
            // internal DB by persist(), and picking the folder again
            // in Settings reloads/repairs the vault.
            Toast.makeText(this, "Vault folder could not be read, so "
                    + "RooTrack did not overwrite it. Your change is "
                    + "saved in the app. Check the folder in Settings.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("saved_at", System.currentTimeMillis());
            root.put("overall_budget", overallBudget);
            JSONArray cats = new JSONArray();
            for (Category cat : categories) {
                JSONObject obj = new JSONObject();
                obj.put("id", cat.id);
                obj.put("name", cat.name);
                obj.put("emoji", cat.emoji);
                obj.put("color", cat.color);
                obj.put("budget", cat.budget);
                cats.put(obj);
            }
            root.put("categories", cats);
            JSONArray txns = new JSONArray();
            for (Txn t : transactions) {
                JSONObject obj = new JSONObject();
                obj.put("id", t.id);
                obj.put("date", t.dateMillis);
                obj.put("amount", t.amount);
                obj.put("category_id", t.categoryId);
                obj.put("notes", t.notes);
                txns.put(obj);
            }
            root.put("transactions", txns);
            JSONObject keywords = new JSONObject();
            for (Map.Entry<String, Long> entry : learnedKeywords.entrySet()) {
                keywords.put(entry.getKey(), entry.getValue());
            }
            root.put("keywords", keywords);
            JSONObject notes = new JSONObject();
            for (Map.Entry<String, String> entry : dayNotes.entrySet()) {
                notes.put(entry.getKey(), entry.getValue());
            }
            root.put("day_notes", notes);
            // Keep the previous complete copy as a backup first, so a
            // save interrupted halfway can never destroy the only data.
            String previous = readVaultFile(VAULT_JSON);
            if (previous != null && isValidVaultJson(previous)) {
                writeVaultFile(VAULT_BACKUP, "application/json", previous);
            }
            // An unreadable/damaged previous file never replaces the
            // last good backup.
            writeVaultFile(VAULT_JSON, "application/json", root.toString(2));
            writeVaultFile(VAULT_CSV, "text/csv", buildCsv());
        } catch (Exception e) {
            Toast.makeText(this, "Could not save to vault folder: "
                    + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private boolean isValidVaultJson(String content) {
        try {
            if (content == null || content.trim().isEmpty()) return false;
            JSONArray cats = new JSONObject(content).optJSONArray("categories");
            return cats != null && cats.length() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    /** Loads data from the vault JSON. Returns false if there is none yet. */
    private boolean loadFromVault() {
        return loadFromVaultFile(VAULT_JSON, false);
    }

    private boolean loadFromVaultFile(String fileName, boolean isBackup) {
        String content = null;
        try {
            content = readVaultFile(fileName);
            if (content == null) return false; // truly no file yet
            if (content.trim().isEmpty()) {
                // File exists but is empty (interrupted write): fall
                // back to the backup instead of overwriting blindly.
                if (!isBackup && loadFromVaultFile(VAULT_BACKUP, true)) {
                    return true;
                }
                vaultFileCorrupt = true;
                return false;
            }
            JSONObject root = new JSONObject(content);
            overallBudget = root.optDouble("overall_budget", 0);
            List<Category> loadedCats = new ArrayList<>();
            JSONArray cats = root.optJSONArray("categories");
            if (cats != null) {
                for (int i = 0; i < cats.length(); i++) {
                    JSONObject obj = cats.getJSONObject(i);
                    Category cat = new Category();
                    cat.id = obj.getLong("id");
                    cat.name = obj.getString("name");
                    cat.emoji = obj.optString("emoji", "🏷️");
                    cat.color = obj.optInt("color", 0xFF5E35B1);
                    cat.budget = obj.optDouble("budget", 0);
                    loadedCats.add(cat);
                }
            }
            if (loadedCats.isEmpty()) {
                if (!isBackup && loadFromVaultFile(VAULT_BACKUP, true)) {
                    return true;
                }
                vaultFileCorrupt = true;
                return false;
            }
            List<Txn> loadedTxns = new ArrayList<>();
            JSONArray txns = root.optJSONArray("transactions");
            if (txns != null) {
                for (int i = 0; i < txns.length(); i++) {
                    JSONObject obj = txns.getJSONObject(i);
                    Txn t = new Txn();
                    t.id = obj.getLong("id");
                    t.dateMillis = obj.getLong("date");
                    t.amount = obj.getDouble("amount");
                    t.categoryId = obj.getLong("category_id");
                    t.notes = obj.optString("notes", "");
                    loadedTxns.add(t);
                }
            }
            Map<String, Long> loadedKeywords = new HashMap<>();
            JSONObject keywords = root.optJSONObject("keywords");
            if (keywords != null) {
                java.util.Iterator<String> keys = keywords.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    loadedKeywords.put(key, keywords.getLong(key));
                }
            }
            Map<String, String> loadedNotes = new HashMap<>();
            JSONObject notes = root.optJSONObject("day_notes");
            if (notes != null) {
                java.util.Iterator<String> noteKeys = notes.keys();
                while (noteKeys.hasNext()) {
                    String key = noteKeys.next();
                    loadedNotes.put(key, notes.getString(key));
                }
            }
            categories = loadedCats;
            transactions = loadedTxns;
            learnedKeywords = loadedKeywords;
            dayNotes = loadedNotes;
            return true;
        } catch (Exception e) {
            if (!isBackup && loadFromVaultFile(VAULT_BACKUP, true)) {
                return true;
            }
            // Any read/parse failure: never overwrite the vault with
            // stale in-memory data (permission revoked, folder moved).
            vaultFileCorrupt = true;
            return false;
        }
    }

    private String buildCsv() {
        StringBuilder csv = new StringBuilder("date,amount,category,notes\n");
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH);
        List<Txn> oldestFirst = new ArrayList<>(transactions);
        Collections.reverse(oldestFirst);
        for (Txn t : oldestFirst) {
            csv.append(format.format(new java.util.Date(t.dateMillis))).append(',')
                    .append(String.format(Locale.ENGLISH, "%.2f", t.amount)).append(',')
                    .append(csvEscape(categoryName(t.categoryId))).append(',')
                    .append(csvEscape(t.notes)).append('\n');
        }
        return csv.toString();
    }

    private Category categoryById(long id) {
        for (Category cat : categories) if (cat.id == id) return cat;
        return null;
    }

    private String categoryName(long id) {
        Category cat = categoryById(id);
        return cat == null ? "Unknown" : cat.name;
    }

    // -------------------------------------------------------------- formatting
    static String rupees(double amount) {
        NumberFormat format = NumberFormat.getCurrencyInstance(new Locale("en", "IN"));
        format.setMaximumFractionDigits(amount == Math.floor(amount) ? 0 : 2);
        format.setMinimumFractionDigits(amount == Math.floor(amount) ? 0 : 2);
        return format.format(amount);
    }

    static String dateLabel(long millis) {
        return new SimpleDateFormat("d MMM yyyy", Locale.ENGLISH)
                .format(new java.util.Date(millis));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------ UI builders
    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private TextView label(String text, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        tv.setTypeface(bold ? appTypefaceBold : appTypeface);
        if (bold && sizeSp >= 16) tv.setLetterSpacing(0.01f);
        return tv;
    }

    private LinearLayout cardLayout() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = rounded(card(), glass ? 28 : 24);
        cardBg.setStroke(Math.max(1, dp(1)), border());
        layout.setBackground(cardBg);
        layout.setElevation(dp(2));
        layout.setPadding(dp(20), dp(20), dp(20), dp(20));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(14));
        layout.setLayoutParams(lp);
        return layout;
    }

    private Button actionButton(String text, boolean filled) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(appTypefaceBold);
        if (filled) {
            GradientDrawable gradient = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xFF0B5E63, 0xFF0F9678});
            gradient.setCornerRadius(dp(16));
            button.setBackground(gradient);
            button.setTextColor(Color.WHITE);
            button.setElevation(dp(2));
        } else {
            GradientDrawable outline = rounded(card(), 16);
            outline.setStroke(Math.max(1, dp(1)), border());
            button.setBackground(outline);
            button.setTextColor(text());
        }
        return button;
    }

    /** Spinner adapter whose closed view uses a readable text colour. */
    private ArrayAdapter<String> spinnerAdapter(List<String> items, int closedColor) {
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View view = super.getView(position, convertView, parent);
                if (view instanceof TextView) {
                    ((TextView) view).setTextColor(closedColor);
                    ((TextView) view).setTextSize(16);
                }
                return view;
            }
        };
        adapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    /** Professional rounded input field styling for dialogs. */
    private void styleInput(EditText input) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFF5F7FA);
        bg.setCornerRadius(dp(12));
        bg.setStroke(Math.max(1, dp(1)), 0xFFE4EAF2);
        input.setBackground(bg);
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        input.setTextColor(0xFF111827);
        input.setHintTextColor(0xFF98A2B3);
    }

    /** Liquid Glass backdrop: soft gradient with blurred colour blobs. */
    private LayerDrawable glassBackground() {
        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                aurora() ? new int[]{0xFF050B14, 0xFF07263B, 0xFF0B2E2A}
                        : dark ? new int[]{0xFF062F42, 0xFF0B3B4D, 0xFF0E3B2F}
                        : new int[]{0xFFBFEFE3, 0xFFE8F6FF, 0xFFFFF3D6});
        GradientDrawable blobA = new GradientDrawable();
        blobA.setShape(GradientDrawable.OVAL);
        blobA.setColor(dark ? 0x5510B981 : 0x6610B981);
        GradientDrawable blobB = new GradientDrawable();
        blobB.setShape(GradientDrawable.OVAL);
        blobB.setColor(dark ? 0x5538BDF8 : 0x6638BDF8);
        GradientDrawable blobC = new GradientDrawable();
        blobC.setShape(GradientDrawable.OVAL);
        blobC.setColor(dark ? 0x44F5C542 : 0x55F5C542);
        LayerDrawable layers = new LayerDrawable(
                new android.graphics.drawable.Drawable[]{base, blobA, blobB, blobC});
        int size = dp(340);
        layers.setLayerSize(1, size, size);
        layers.setLayerGravity(1, Gravity.TOP | Gravity.START);
        layers.setLayerInset(1, -dp(120), dp(180), 0, 0);
        layers.setLayerSize(2, size, size);
        layers.setLayerGravity(2, Gravity.TOP | Gravity.END);
        layers.setLayerInset(2, 0, dp(420), -dp(140), 0);
        layers.setLayerSize(3, dp(260), dp(260));
        layers.setLayerGravity(3, Gravity.BOTTOM | Gravity.START);
        layers.setLayerInset(3, -dp(80), 0, 0, -dp(60));
        return layers;
    }

    /** Fade + rise entrance for a view, with optional stagger delay. */
    private void animateIn(View view, int delayMs) {
        view.setAlpha(0f);
        view.setTranslationY(dp(26));
        view.animate().alpha(1f).translationY(0f)
                .setDuration(450)
                .setStartDelay(delayMs)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .start();
    }

    private void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        if (glass || aurora()) {
            root.setBackground(glassBackground());
        } else {
            root.setBackgroundColor(bg());
        }

        // Header with gradient, logo mark and month total
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable headerBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                glass ? new int[]{0xE6062F42, 0xD90B5E63, 0xCC0F9678}
                        : new int[]{0xFF062F42, 0xFF0B5E63, 0xFF0F9678});
        header.setBackground(headerBg);
        int statusBarHeight = 0;
        int statusBarRes = getResources().getIdentifier(
                "status_bar_height", "dimen", "android");
        if (statusBarRes > 0) {
            statusBarHeight = getResources().getDimensionPixelSize(statusBarRes);
        }
        header.setPadding(dp(20), statusBarHeight + dp(16), dp(20), dp(20));

        LinearLayout brandRow = new LinearLayout(this);
        brandRow.setOrientation(LinearLayout.HORIZONTAL);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        int logoRes = getResources().getIdentifier(
                "ic_launcher", "mipmap", getPackageName());
        if (logoRes != 0) logo.setImageResource(logoRes);
        logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        logo.setLayoutParams(new LinearLayout.LayoutParams(dp(54), dp(54)));
        brandRow.addView(logo);
        LinearLayout brandTexts = new LinearLayout(this);
        brandTexts.setOrientation(LinearLayout.VERTICAL);
        brandTexts.setPadding(dp(14), 0, 0, 0);
        TextView title = label("RooTrack", 20, Color.WHITE, true);
        brandTexts.addView(title);
        TextView tagline = label("Know Where Your Money Goes.", 12, 0xFFCDEAE4, false);
        brandTexts.addView(tagline);
        brandRow.addView(brandTexts);
        header.addView(brandRow);

        headerSubtitle = label("", 13, 0xFFCDEAE4, false);
        headerSubtitle.setPadding(0, dp(18), 0, 0);
        headerSubtitle.setLetterSpacing(0.08f);
        header.addView(headerSubtitle);
        headerTotal = label(rupees(0), 38, Color.WHITE, true);
        header.addView(headerTotal);

        root.addView(header);

        // Content with floating add button
        FrameLayout frame = new FrameLayout(this);
        frame.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        ScrollView scroll = new ScrollView(this);
        mainScroll = scroll;
        scroll.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        contentRoot = new LinearLayout(this);
        contentRoot.setOrientation(LinearLayout.VERTICAL);
        contentRoot.setPadding(dp(16), dp(16), dp(16), dp(96));
        scroll.addView(contentRoot);
        frame.addView(scroll);

        Button fab = new Button(this);
        fab.setText("+  Add");
        fab.setTextSize(16);
        fab.setAllCaps(false);
        fab.setTypeface(appTypefaceBold);
        fab.setTextColor(Color.WHITE);
        fab.setContentDescription("Add expense");
        GradientDrawable fabBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0B5E63, 0xFF0F9678});
        fabBg.setCornerRadius(dp(18));
        fab.setBackground(fabBg);
        fab.setElevation(dp(6));
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(dp(112), dp(56));
        fabLp.gravity = Gravity.BOTTOM | Gravity.END;
        fabLp.setMargins(0, 0, dp(20), dp(20));
        fab.setLayoutParams(fabLp);
        fab.setOnClickListener(v -> {
            v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90)
                    .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f)
                            .setDuration(150).start())
                    .start();
            presetDateMillis = -1;
            showExpenseDialog(null);
        });
        frame.addView(fab);
        root.addView(frame);

        // Bottom navigation
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(card());
        nav.setElevation(dp(8));
        nav.setPadding(dp(8), dp(8), dp(8), dp(8));
        String[][] tabs = {
                {"⌂", "Home"},
                {"≡", "History"},
                {"✦", "Ask AI"},
                {"⚙", "Settings"},
        };
        tabButtons.clear();
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            Button tab = new Button(this);
            tab.setText(tabs[i][0] + "\n" + tabs[i][1]);
            tab.setAllCaps(false);
            tab.setTextSize(12);
            tab.setLineSpacing(0f, 1.05f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(58), 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            tab.setLayoutParams(lp);
            tab.setOnClickListener(v -> {
                v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90)
                        .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f)
                                .setDuration(140).start())
                        .start();
                currentTab = index;
                render();
            });
            tabButtons.add(tab);
            nav.addView(tab);
        }
        root.addView(nav);

        setContentView(root);
    }

    private void render() {
        ensureViewedMonth();
        headerSubtitle.setText("Spent in "
                + monthTitle(viewedYear, viewedMonth));
        double headerValue = totalInMonth(viewedYear, viewedMonth);
        if (!countUpDone) {
            countUpDone = true;
            ValueAnimator countUp = ValueAnimator.ofFloat(0f, (float) headerValue);
            countUp.setDuration(900);
            countUp.setInterpolator(new DecelerateInterpolator());
            countUp.addUpdateListener(a -> headerTotal.setText(
                    rupees(((Float) a.getAnimatedValue()).doubleValue())));
            countUp.start();
        } else {
            headerTotal.setText(rupees(headerValue));
        }

        for (int i = 0; i < tabButtons.size(); i++) {
            Button tab = tabButtons.get(i);
            if (i == currentTab) {
                tab.setBackground(rounded(aurora() ? 0xFF123B3A : dark ? 0xFF14332F : 0xFFE1F3EF, 16));
                tab.setTextColor(primary());
                tab.setTypeface(appTypefaceBold);
            } else {
                tab.setBackground(rounded(card(), 16));
                tab.setTextColor(subText());
                tab.setTypeface(appTypeface);
            }
        }

        contentRoot.removeAllViews();
        try {
            switch (currentTab) {
                case 1:
                    renderHistory();
                    break;
                case 2:
                    renderAskAi();
                    break;
                case 3:
                    renderSettings();
                    break;
                default:
                    renderHome();
            }
        } catch (Throwable e) {
            contentRoot.removeAllViews();
            LinearLayout errorCard = cardLayout();
            errorCard.addView(label("Something went wrong on this screen.",
                    16, text(), true));
            TextView detail = label(e.toString()
                    + "\n\nPlease screenshot this and send it to Muse.",
                    14, subText(), false);
            detail.setPadding(0, dp(8), 0, 0);
            errorCard.addView(detail);
            contentRoot.addView(errorCard);
        }
        for (int i = 0; i < contentRoot.getChildCount(); i++) {
            animateIn(contentRoot.getChildAt(i), Math.min(i, 8) * 60);
        }
    }

    // ------------------------------------------------------------- aggregates
    private boolean sameMonth(long millis, int year, int month) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        return c.get(Calendar.YEAR) == year && c.get(Calendar.MONTH) == month;
    }

    private double totalInMonth(int year, int month) {
        double total = 0;
        for (Txn t : transactions) if (sameMonth(t.dateMillis, year, month)) total += t.amount;
        return total;
    }

    private Map<Long, Double> totalsByCategory(int year, int month) {
        Map<Long, Double> totals = new LinkedHashMap<>();
        for (Txn t : transactions) {
            if (sameMonth(t.dateMillis, year, month)) {
                Double current = totals.get(t.categoryId);
                totals.put(t.categoryId, (current == null ? 0 : current) + t.amount);
            }
        }
        return totals;
    }

    private double spentThisMonth(long categoryId) {
        Calendar now = Calendar.getInstance();
        double total = 0;
        for (Txn t : transactions) {
            if (t.categoryId == categoryId && sameMonth(t.dateMillis,
                    now.get(Calendar.YEAR), now.get(Calendar.MONTH))) {
                total += t.amount;
            }
        }
        return total;
    }

    private double totalBudget() {
        if (!budgetsEnabled) return 0;
        if (overallBudget > 0) return overallBudget;
        double total = 0;
        for (Category cat : categories) total += cat.budget;
        return total;
    }

    private View statCard(String title, double amount) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = rounded(card(), 20);
        bg.setStroke(Math.max(1, dp(1)), border());
        box.setBackground(bg);
        box.setElevation(dp(2));
        box.setPadding(dp(14), dp(14), dp(14), dp(14));
        TextView titleView = label(title.toUpperCase(Locale.ENGLISH), 11, subText(), true);
        titleView.setLetterSpacing(0.08f);
        box.addView(titleView);
        TextView value = label(rupees(amount), 18, text(), true);
        value.setPadding(0, dp(4), 0, 0);
        box.addView(value);
        return box;
    }

    // ------------------------------------------------------------------- home
    // --------------------------------------------------------- smart calendar
    private long presetDateMillis = -1;

    private boolean isFutureDay(long millis) {
        Calendar today = Calendar.getInstance();
        return millis >= startOfDay(today) + 24L * 60 * 60 * 1000;
    }

    private void ensureViewedMonth() {
        if (viewedYear < 0) {
            Calendar now = Calendar.getInstance();
            viewedYear = now.get(Calendar.YEAR);
            viewedMonth = now.get(Calendar.MONTH);
        }
    }

    private String monthTitle(int year, int month) {
        Calendar c = Calendar.getInstance();
        c.set(year, month, 1);
        return new SimpleDateFormat("MMMM yyyy", Locale.ENGLISH)
                .format(c.getTime());
    }

    private String monthShort(int year, int month) {
        Calendar c = Calendar.getInstance();
        c.set(year, month, 1);
        return new SimpleDateFormat("MMM", Locale.ENGLISH).format(c.getTime());
    }

    private void shiftMonth(int delta) {
        ensureViewedMonth();
        Calendar c = Calendar.getInstance();
        c.set(viewedYear, viewedMonth, 1);
        c.add(Calendar.MONTH, delta);
        viewedYear = c.get(Calendar.YEAR);
        viewedMonth = c.get(Calendar.MONTH);
        render();
    }

    /** Big labelled month navigation: ‹ Nov | December 2026 | Dec › */
    private View monthNavRow() {
        ensureViewedMonth();
        Calendar prev = Calendar.getInstance();
        prev.set(viewedYear, viewedMonth, 1);
        prev.add(Calendar.MONTH, -1);
        Calendar next = Calendar.getInstance();
        next.set(viewedYear, viewedMonth, 1);
        next.add(Calendar.MONTH, 1);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        Button prevButton = actionButton("‹ " + monthShort(
                prev.get(Calendar.YEAR), prev.get(Calendar.MONTH)), false);
        prevButton.setLayoutParams(new LinearLayout.LayoutParams(
                dp(86), dp(50)));
        prevButton.setOnClickListener(v -> shiftMonth(-1));
        row.addView(prevButton);
        Button title = actionButton(monthTitle(viewedYear, viewedMonth), false);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, dp(50), 1f);
        titleLp.setMargins(dp(8), 0, dp(8), 0);
        title.setLayoutParams(titleLp);
        title.setOnClickListener(v -> showMonthPicker());
        row.addView(title);
        Button nextButton = actionButton(monthShort(
                next.get(Calendar.YEAR), next.get(Calendar.MONTH)) + " ›", false);
        nextButton.setLayoutParams(new LinearLayout.LayoutParams(
                dp(86), dp(50)));
        nextButton.setOnClickListener(v -> shiftMonth(1));
        row.addView(nextButton);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.setMargins(0, 0, 0, dp(14));
        row.setLayoutParams(rowLp);
        return row;
    }

    private void showMonthPicker() {
        ensureViewedMonth();
        final int[] pickerYear = {viewedYear};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        final AlertDialog[] dialogHolder = new AlertDialog[1];
        LinearLayout shortcuts = new LinearLayout(this);
        shortcuts.setOrientation(LinearLayout.HORIZONTAL);
        Calendar now = Calendar.getInstance();
        Button thisMonth = actionButton("This month", true);
        thisMonth.setLayoutParams(new LinearLayout.LayoutParams(
                0, dp(48), 1f));
        thisMonth.setOnClickListener(v -> {
            viewedYear = now.get(Calendar.YEAR);
            viewedMonth = now.get(Calendar.MONTH);
            dialogHolder[0].dismiss();
            render();
        });
        shortcuts.addView(thisMonth);
        Button lastMonth = actionButton("Last month", false);
        LinearLayout.LayoutParams lastLp = new LinearLayout.LayoutParams(
                0, dp(48), 1f);
        lastLp.setMargins(dp(8), 0, 0, 0);
        lastMonth.setLayoutParams(lastLp);
        lastMonth.setOnClickListener(v -> {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.MONTH, -1);
            viewedYear = c.get(Calendar.YEAR);
            viewedMonth = c.get(Calendar.MONTH);
            dialogHolder[0].dismiss();
            render();
        });
        shortcuts.addView(lastMonth);
        box.addView(shortcuts);
        final TextView yearLabel = label("", 17, 0xFF111827, true);
        yearLabel.setGravity(Gravity.CENTER);
        LinearLayout yearRow = new LinearLayout(this);
        yearRow.setOrientation(LinearLayout.HORIZONTAL);
        yearRow.setGravity(Gravity.CENTER_VERTICAL);
        yearRow.setPadding(0, dp(12), 0, dp(8));
        Button yearPrev = actionButton("‹", false);
        yearPrev.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(48)));
        yearRow.addView(yearPrev);
        yearLabel.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        yearRow.addView(yearLabel);
        Button yearNext = actionButton("›", false);
        yearNext.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(48)));
        yearRow.addView(yearNext);
        box.addView(yearRow);
        final LinearLayout monthsBox = new LinearLayout(this);
        monthsBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(monthsBox);
        final Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            yearLabel.setText(String.valueOf(pickerYear[0]));
            monthsBox.removeAllViews();
            for (int rowIndex = 0; rowIndex < 4; rowIndex++) {
                LinearLayout monthRow = new LinearLayout(this);
                monthRow.setOrientation(LinearLayout.HORIZONTAL);
                for (int col = 0; col < 3; col++) {
                    final int month = rowIndex * 3 + col;
                    double total = totalInMonth(pickerYear[0], month);
                    Button monthButton = actionButton(monthShort(pickerYear[0], month)
                            + "\n" + rupees(total),
                            pickerYear[0] == viewedYear && month == viewedMonth);
                    monthButton.setTextSize(13);
                    LinearLayout.LayoutParams monthLp = new LinearLayout.LayoutParams(
                            0, dp(58), 1f);
                    monthLp.setMargins(dp(3), dp(3), dp(3), dp(3));
                    monthButton.setLayoutParams(monthLp);
                    monthButton.setOnClickListener(v -> {
                        viewedYear = pickerYear[0];
                        viewedMonth = month;
                        dialogHolder[0].dismiss();
                        render();
                    });
                    monthRow.addView(monthButton);
                }
                monthsBox.addView(monthRow);
            }
        };
        yearPrev.setOnClickListener(v -> { pickerYear[0]--; rebuild[0].run(); });
        yearNext.setOnClickListener(v -> { pickerYear[0]++; rebuild[0].run(); });
        rebuild[0].run();
        dialogHolder[0] = new AlertDialog.Builder(this)
                .setTitle("Jump to month")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .create();
        dialogHolder[0].show();
    }

    private Map<Integer, Double> dayTotals(int year, int month) {
        Map<Integer, Double> totals = new HashMap<>();
        for (Txn t : transactions) {
            if (sameMonth(t.dateMillis, year, month)) {
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(t.dateMillis);
                int day = c.get(Calendar.DAY_OF_MONTH);
                Double current = totals.get(day);
                totals.put(day, (current == null ? 0 : current) + t.amount);
            }
        }
        return totals;
    }

    /** Month grid. full=true shows day totals; compact is a heat-map. */
    private View calendarGrid(final boolean full) {
        ensureViewedMonth();
        Calendar first = Calendar.getInstance();
        first.set(viewedYear, viewedMonth, 1);
        int daysInMonth = first.getActualMaximum(Calendar.DAY_OF_MONTH);
        int startOffset = first.get(Calendar.DAY_OF_WEEK) - 1; // Sunday first
        Map<Integer, Double> totals = dayTotals(viewedYear, viewedMonth);
        double maxDay = 0;
        for (double v : totals.values()) maxDay = Math.max(maxDay, v);
        Calendar today = Calendar.getInstance();
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        String[] weekdays = {"S", "M", "T", "W", "T", "F", "S"};
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        for (String weekday : weekdays) {
            TextView cell = label(weekday, 12, subText(), true);
            cell.setGravity(Gravity.CENTER);
            cell.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            headerRow.addView(cell);
        }
        grid.addView(headerRow);
        int cellIndex = 0;
        while (cellIndex < startOffset + daysInMonth) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 7; col++, cellIndex++) {
                int day = cellIndex - startOffset + 1;
                if (day < 1 || day > daysInMonth) {
                    View empty = new View(this);
                    empty.setLayoutParams(new LinearLayout.LayoutParams(
                            0, dp(full ? 58 : 44), 1f));
                    row.addView(empty);
                    continue;
                }
                final int dayFinal = day;
                double amount = totals.containsKey(day) ? totals.get(day) : 0;
                boolean isToday = today.get(Calendar.YEAR) == viewedYear
                        && today.get(Calendar.MONTH) == viewedMonth
                        && today.get(Calendar.DAY_OF_MONTH) == day;
                boolean selected = false;
                if (selectedDayMillis > 0) {
                    Calendar sel = Calendar.getInstance();
                    sel.setTimeInMillis(selectedDayMillis);
                    selected = sel.get(Calendar.YEAR) == viewedYear
                            && sel.get(Calendar.MONTH) == viewedMonth
                            && sel.get(Calendar.DAY_OF_MONTH) == day;
                }
                Calendar noteDay = Calendar.getInstance();
                noteDay.set(viewedYear, viewedMonth, day);
                boolean hasNote = dayNotes.containsKey(dayKey(
                        noteDay.getTimeInMillis()));
                String cellText = full
                        ? day + (hasNote ? " ✎" : "")
                        + (amount > 0 ? "\n" + rupees(amount) : "")
                        : day + (hasNote ? "•" : "");
                Button cell = new Button(this);
                cell.setText(cellText);
                cell.setAllCaps(false);
                cell.setTextSize(full ? 11 : 13);
                cell.setTypeface(appTypefaceBold);
                float heat = maxDay > 0 ? (float) (amount / maxDay) : 0f;
                int cellColor;
                if (selected) {
                    cellColor = primary();
                    cell.setTextColor(Color.WHITE);
                } else if (amount > 0) {
                    int alpha = 60 + (int) (170 * heat);
                    cellColor = Color.argb(alpha, 11, 122, 110);
                    cell.setTextColor(heat > 0.55f ? Color.WHITE : text());
                } else {
                    cellColor = track();
                    cell.setTextColor(subText());
                }
                GradientDrawable cellBg = rounded(cellColor, 12);
                if (isToday) {
                    cellBg.setStroke(dp(2), 0xFFF5C542);
                }
                cell.setBackground(cellBg);
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                        0, dp(full ? 58 : 44), 1f);
                cellLp.setMargins(dp(2), dp(2), dp(2), dp(2));
                cell.setLayoutParams(cellLp);
                cell.setPadding(0, 0, 0, 0);
                Calendar cellDay = Calendar.getInstance();
                cellDay.set(viewedYear, viewedMonth, dayFinal, 12, 0, 0);
                if (isFutureDay(cellDay.getTimeInMillis())) {
                    cell.setEnabled(false);
                    cell.setAlpha(0.35f);
                }
                cell.setOnClickListener(v -> {
                    Calendar chosen = Calendar.getInstance();
                    chosen.set(viewedYear, viewedMonth, dayFinal, 12, 0, 0);
                    chosen.set(Calendar.MILLISECOND, 0);
                    selectedDayMillis = chosen.getTimeInMillis();
                    currentTab = 1;
                    historyCalendar = true;
                    scrollToDayCard = true;
                    render();
                });
                row.addView(cell);
            }
            grid.addView(row);
        }
        return grid;
    }

    private LinearLayout calendarInsightsCard() {
        ensureViewedMonth();
        Calendar first = Calendar.getInstance();
        first.set(viewedYear, viewedMonth, 1);
        int daysInMonth = first.getActualMaximum(Calendar.DAY_OF_MONTH);
        Map<Integer, Double> totals = dayTotals(viewedYear, viewedMonth);
        double monthTotal = totalInMonth(viewedYear, viewedMonth);
        Calendar today = Calendar.getInstance();
        boolean isCurrentMonth = today.get(Calendar.YEAR) == viewedYear
                && today.get(Calendar.MONTH) == viewedMonth;
        int elapsed = isCurrentMonth
                ? today.get(Calendar.DAY_OF_MONTH) : daysInMonth;
        double highest = 0;
        int highestDay = 0;
        int noSpend = 0;
        for (int day = 1; day <= elapsed; day++) {
            double amount = totals.containsKey(day) ? totals.get(day) : 0;
            if (amount == 0) noSpend++;
            if (amount > highest) { highest = amount; highestDay = day; }
        }
        double dailyAverage = elapsed > 0 ? monthTotal / elapsed : 0;
        double projected = dailyAverage * daysInMonth;
        double budget = totalBudget();
        int remainingDays = Math.max(1, daysInMonth - elapsed + 1);
        double safePerDay = budget > 0
                ? Math.max(0, budget - monthTotal) / remainingDays : 0;
        String[] weekdayNames = {"Sundays", "Mondays", "Tuesdays",
                "Wednesdays", "Thursdays", "Fridays", "Saturdays"};
        double[] weekdayTotals = new double[7];
        int[] weekdayCounts = new int[7];
        for (Txn t : transactions) {
            if (sameMonth(t.dateMillis, viewedYear, viewedMonth)) {
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(t.dateMillis);
                weekdayTotals[c.get(Calendar.DAY_OF_WEEK) - 1] += t.amount;
            }
        }
        for (int day = 1; day <= elapsed; day++) {
            Calendar c = Calendar.getInstance();
            c.set(viewedYear, viewedMonth, day);
            weekdayCounts[c.get(Calendar.DAY_OF_WEEK) - 1]++;
        }
        int priciestWeekday = 0;
        double priciestAverage = -1;
        for (int i = 0; i < 7; i++) {
            double avg = weekdayCounts[i] > 0
                    ? weekdayTotals[i] / weekdayCounts[i] : 0;
            if (avg > priciestAverage) {
                priciestAverage = avg;
                priciestWeekday = i;
            }
        }
        LinearLayout card = cardLayout();
        card.addView(label("Smart insights", 17, text(), true));
        String[] lines = {
                "Daily average: " + rupees(dailyAverage),
                highest > 0 ? "Highest day: " + highestDay + " "
                        + monthShort(viewedYear, viewedMonth)
                        + " (" + rupees(highest) + ")" : "Highest day: —",
                "No-spend days: " + noSpend,
                budget > 0 ? "Safe to spend: " + rupees(safePerDay) + " / day"
                        : budgetsEnabled
                        ? "Set a budget to see safe-to-spend per day"
                        : "Budgets are off (Settings)",
                "Projected month-end: " + rupees(projected),
                monthTotal > 0 ? "You spend most on " + weekdayNames[priciestWeekday]
                        : "Add expenses to see weekday patterns",
        };
        for (String line : lines) {
            TextView lineView = label("•  " + line, 15, subText(), false);
            lineView.setPadding(0, dp(5), 0, 0);
            card.addView(lineView);
        }
        return card;
    }

    private void renderHome() {
        ensureViewedMonth();
        Calendar now = Calendar.getInstance();
        int year = viewedYear;
        int month = viewedMonth;
        contentRoot.addView(monthNavRow());
        Calendar realNow = Calendar.getInstance();
        if (viewedYear != realNow.get(Calendar.YEAR)
                || viewedMonth != realNow.get(Calendar.MONTH)) {
            LinearLayout viewingCard = cardLayout();
            viewingCard.addView(label("👀  Viewing "
                            + new SimpleDateFormat("MMMM yyyy", Locale.ENGLISH)
                            .format(new java.util.Date(
                                    new Calendar.Builder()
                                            .setDate(viewedYear, viewedMonth, 1)
                                            .build().getTimeInMillis())),
                    16, 0xFFF5C542, true));
            Button backButton = actionButton("Back to "
                    + new SimpleDateFormat("MMM yyyy", Locale.ENGLISH)
                    .format(realNow.getTime()), true);
            LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
            backLp.setMargins(0, dp(10), 0, 0);
            backButton.setLayoutParams(backLp);
            backButton.setOnClickListener(v -> {
                Calendar c = Calendar.getInstance();
                viewedYear = c.get(Calendar.YEAR);
                viewedMonth = c.get(Calendar.MONTH);
                render();
            });
            viewingCard.addView(backButton);
            contentRoot.addView(viewingCard);
        }
        // Breakdown mismatch repair banner (e.g. "30 + 13" saved as ₹56)
        for (final Txn t : transactions) {
            if (isBreakdown(t.notes)) {
                double sum = breakdownSum(t.notes);
                if (sum > 0 && Math.abs(sum - t.amount) > 0.005) {
                    LinearLayout fixCard = cardLayout();
                    fixCard.addView(label("⚠️  " + t.notes + " = "
                                    + rupees(sum) + ", but saved as "
                                    + rupees(t.amount) + " ("
                                    + categoryName(t.categoryId) + ", "
                                    + dateLabel(t.dateMillis) + ")",
                            15, 0xFFD32F2F, true));
                    Button fixButton = actionButton(
                            "Fix amount to " + rupees(sum), true);
                    LinearLayout.LayoutParams fixLp =
                            new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
                    fixLp.setMargins(0, dp(10), 0, 0);
                    fixButton.setLayoutParams(fixLp);
                    fixButton.setOnClickListener(v -> {
                        t.amount = sum;
                        persist();
                        reload();
                    });
                    fixCard.addView(fixButton);
                    contentRoot.addView(fixCard);
                    break;
                }
            }
        }
        double monthTotal = totalInMonth(year, month);
        double budget = totalBudget();

        // Budget summary card
        LinearLayout budgetCard = cardLayout();
        if (budget > 0) {
            boolean over = monthTotal > budget;
            budgetCard.addView(label(
                    over ? "Over budget by " + rupees(monthTotal - budget)
                            : rupees(budget - monthTotal) + " left of "
                            + rupees(budget) + " budget",
                    16, over ? 0xFFD32F2F : text(), true));
            budgetCard.addView(progressBar(monthTotal / budget,
                    over ? 0xFFD32F2F : primary()));
        } else {
            budgetCard.addView(label("No monthly budget set yet.",
                    15, subText(), false));
        }
        Button editBudgets = actionButton(
                budget > 0 ? "✏️  Edit budgets" : "➕  Set a monthly budget", false);
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        editLp.setMargins(0, dp(10), 0, 0);
        editBudgets.setLayoutParams(editLp);
        editBudgets.setOnClickListener(v -> {
            currentTab = 3;
            render();
        });
        budgetCard.addView(editBudgets);
        if (budgetsEnabled) contentRoot.addView(budgetCard);

        // Today / week / month stat chips
        long nowMillis = System.currentTimeMillis();
        long dayMillis = 24L * 60 * 60 * 1000;
        double todayTotal = 0;
        double weekTotal = 0;
        long todayStart = startOfDay(now);
        long weekStart = todayStart - 6 * dayMillis;
        for (Txn t : transactions) {
            if (isFutureDay(t.dateMillis)) continue;
            if (t.dateMillis >= todayStart) todayTotal += t.amount;
            if (t.dateMillis >= weekStart) weekTotal += t.amount;
        }
        double currentMonthTotal = totalInMonth(
                now.get(Calendar.YEAR), now.get(Calendar.MONTH));
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        String[] statTitles = {"Today", "Last 7 days", "This month"};
        double[] statValues = {todayTotal, weekTotal, currentMonthTotal};
        for (int i = 0; i < statTitles.length; i++) {
            View chip = statCard(statTitles[i], statValues[i]);
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            chipLp.setMargins(i == 0 ? 0 : dp(6), 0, i == 2 ? 0 : dp(6), dp(14));
            chip.setLayoutParams(chipLp);
            stats.addView(chip);
        }
        contentRoot.addView(stats);

        // Smart Calendar preview (heat-map)
        LinearLayout calendarCard = cardLayout();
        calendarCard.addView(label("Smart Calendar", 17, text(), true));
        TextView calendarHint = label(
                "Darker day = spent more • Gold ring = today • Tap a day",
                13, subText(), false);
        calendarHint.setPadding(0, dp(2), 0, dp(10));
        calendarCard.addView(calendarHint);
        calendarCard.addView(calendarGrid(false));
        contentRoot.addView(calendarCard);

        // Weekly insight card
        LinearLayout insightCard = cardLayout();
        insightCard.addView(label("✨ Weekly insight", 16, text(), true));
        TextView insight = label(weeklyInsight(), 15, subText(), false);
        insight.setPadding(0, dp(6), 0, 0);
        insightCard.addView(insight);
        contentRoot.addView(insightCard);

        if (transactions.isEmpty()) {
            LinearLayout empty = cardLayout();
            empty.addView(label("No expenses yet.\nTap + Add Expense to log "
                    + "your first bus fare, chai, or canteen lunch.",
                    16, subText(), false));
            contentRoot.addView(empty);
            return;
        }

        Button totalsChartButton = actionButton(
                "📊  Check your total — date to date / month to month", true);
        LinearLayout.LayoutParams totalsChartLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        totalsChartLp.setMargins(0, 0, 0, dp(14));
        totalsChartButton.setLayoutParams(totalsChartLp);
        totalsChartButton.setOnClickListener(v -> showTotalsDialog());
        contentRoot.addView(totalsChartButton);

        // Category donut + legend
        Map<Long, Double> totals = totalsByCategory(year, month);
        LinearLayout chartCard = cardLayout();
        chartCard.addView(label("Spending by category", 17, text(), true));
        if (totals.isEmpty()) {
            TextView none = label("Nothing spent this month yet.", 15, subText(), false);
            none.setPadding(0, dp(8), 0, 0);
            chartCard.addView(none);
        } else {
            List<Map.Entry<Long, Double>> entries =
                    new ArrayList<>(totals.entrySet());
            Collections.sort(entries,
                    (a, b) -> Double.compare(b.getValue(), a.getValue()));
            DonutView donut = new DonutView(this, entries, this);
            donut.post(donut::animateIn);
            LinearLayout.LayoutParams donutLp = new LinearLayout.LayoutParams(
                    dp(190), dp(190));
            donutLp.gravity = Gravity.CENTER_HORIZONTAL;
            donutLp.setMargins(0, dp(10), 0, dp(6));
            donut.setLayoutParams(donutLp);
            chartCard.addView(donut);
            Map<Long, Integer> percents = largestRemainderPercents(
                    entries, monthTotal);
            for (Map.Entry<Long, Double> entry : entries) {
                Category cat = categoryById(entry.getKey());
                int percent = percents.containsKey(entry.getKey())
                        ? percents.get(entry.getKey()) : 0;
                chartCard.addView(legendRow(cat,
                        rupees(entry.getValue()) + "  (" + percent + "%)",
                        monthTotal == 0 ? 0 : entry.getValue() / monthTotal));
            }
        }
        contentRoot.addView(chartCard);

        // Monthly trend (last 6 months, horizontal bars)
        LinearLayout trendCard = cardLayout();
        trendCard.addView(label("Monthly trend", 17, text(), true));
        double max = 0;
        List<Double> trendTotals = new ArrayList<>();
        List<String> trendLabels = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.MONTH, -i);
            double total = totalInMonth(c.get(Calendar.YEAR), c.get(Calendar.MONTH));
            trendTotals.add(total);
            trendLabels.add(new SimpleDateFormat("MMM yy", Locale.ENGLISH)
                    .format(c.getTime()));
            if (total > max) max = total;
        }
        trendCard.addView(label("Tap a month to view it", 13, subText(), false));
        for (int i = 0; i < trendTotals.size(); i++) {
            final int monthsAgo = 5 - i;
            View trendRow = barRow(trendLabels.get(i),
                    max == 0 ? 0 : trendTotals.get(i) / max,
                    rupees(trendTotals.get(i)), primary());
            trendRow.setOnClickListener(v -> {
                Calendar c = Calendar.getInstance();
                c.add(Calendar.MONTH, -monthsAgo);
                viewedYear = c.get(Calendar.YEAR);
                viewedMonth = c.get(Calendar.MONTH);
                render();
            });
            trendCard.addView(trendRow);
        }
        contentRoot.addView(trendCard);

        // Per-category budgets
        LinearLayout budgetsCard = cardLayout();
        budgetsCard.addView(label("Budgets this month", 17, text(), true));
        boolean anyBudget = false;
        for (Category cat : categories) {
            if (cat.budget <= 0) continue;
            anyBudget = true;
            double spent = spentThisMonth(cat.id);
            double fraction = spent / cat.budget;
            int color = fraction > 1 ? 0xFFD32F2F
                    : fraction >= 0.8 ? 0xFFFB8C00 : cat.color;
            TextView row = label(cat.emoji + "  " + cat.name + "    "
                    + rupees(spent) + " / " + rupees(cat.budget),
                    15, fraction > 1 ? 0xFFD32F2F : text(), false);
            row.setPadding(0, dp(10), 0, dp(2));
            budgetsCard.addView(row);
            budgetsCard.addView(progressBar(fraction, color));
        }
        if (!anyBudget) {
            TextView none = label("Set a budget per category in Settings.",
                    15, subText(), false);
            none.setPadding(0, dp(8), 0, 0);
            budgetsCard.addView(none);
        }
        contentRoot.addView(budgetsCard);

        // Recent expenses
        LinearLayout recentCard = cardLayout();
        recentCard.addView(label("Recent expenses", 17, text(), true));
        int shown = 0;
        for (Txn t : transactions) {
            if (shown++ >= 5) break;
            recentCard.addView(txnRow(t));
        }
        contentRoot.addView(recentCard);
    }

    private Map<Long, Integer> largestRemainderPercents(
            List<Map.Entry<Long, Double>> entries, double total) {
        Map<Long, Integer> result = new HashMap<>();
        if (total <= 0) return result;
        int assigned = 0;
        List<Map.Entry<Long, Double>> remainders = new ArrayList<>();
        for (Map.Entry<Long, Double> e : entries) {
            double exact = e.getValue() / total * 100;
            int floor = (int) Math.floor(exact);
            result.put(e.getKey(), floor);
            assigned += floor;
            remainders.add(new java.util.AbstractMap.SimpleEntry<>(
                    e.getKey(), exact - floor));
        }
        Collections.sort(remainders,
                (a, b) -> Double.compare(b.getValue(), a.getValue()));
        for (int i = 0; assigned < 100 && i < remainders.size(); i++) {
            long key = remainders.get(i).getKey();
            result.put(key, result.get(key) + 1);
            assigned++;
        }
        return result;
    }

    /** Simple totals: pick a range, see total + category + month breakdown. */
    private void showTotalsDialog() {
        final long[] range = new long[2]; // from, to (inclusive days)
        Calendar now = Calendar.getInstance();
        Calendar first = Calendar.getInstance();
        first.set(now.get(Calendar.YEAR), now.get(Calendar.MONTH), 1);
        range[0] = startOfDay(first);
        range[1] = startOfDay(now);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        final TextView result = label("", 15, 0xFF111827, false);
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            long from = range[0];
            long toExclusive = range[1] + 24L * 60 * 60 * 1000;
            double total = 0;
            int count = 0;
            Map<Long, Double> byCat = new HashMap<>();
            Map<String, Double> byMonth = new java.util.TreeMap<>();
            for (Txn t : transactions) {
                if (t.dateMillis >= from && t.dateMillis < toExclusive
                        && !isFutureDay(t.dateMillis)) {
                    total += t.amount;
                    count++;
                    byCat.put(t.categoryId,
                            (byCat.containsKey(t.categoryId)
                                    ? byCat.get(t.categoryId) : 0) + t.amount);
                    String mk = new SimpleDateFormat("yyyy-MM", Locale.ENGLISH)
                            .format(new java.util.Date(t.dateMillis));
                    byMonth.put(mk, (byMonth.containsKey(mk)
                            ? byMonth.get(mk) : 0) + t.amount);
                }
            }
            long days = Math.max(1,
                    (range[1] - range[0]) / (24L * 60 * 60 * 1000) + 1);
            StringBuilder sb = new StringBuilder();
            sb.append(dateLabel(range[0])).append("  →  ")
                    .append(dateLabel(range[1])).append("\n\n");
            sb.append("Total spent: ").append(rupees(total)).append("\n");
            sb.append(count).append(" expenses • ").append(days)
                    .append(" days • avg ").append(rupees(total / days))
                    .append("/day\n\nBy category:\n");
            List<Map.Entry<Long, Double>> catEntries =
                    new ArrayList<>(byCat.entrySet());
            Collections.sort(catEntries,
                    (a, b) -> Double.compare(b.getValue(), a.getValue()));
            Map<Long, Integer> pct = largestRemainderPercents(catEntries, total);
            for (Map.Entry<Long, Double> e : catEntries) {
                sb.append("• ").append(categoryName(e.getKey())).append(": ")
                        .append(rupees(e.getValue())).append(" (")
                        .append(pct.containsKey(e.getKey())
                                ? pct.get(e.getKey()) : 0)
                        .append("%)\n");
            }
            if (byMonth.size() > 1) {
                sb.append("\nMonth by month:\n");
                for (Map.Entry<String, Double> e : byMonth.entrySet()) {
                    sb.append("• ").append(e.getKey()).append(": ")
                            .append(rupees(e.getValue())).append("\n");
                }
            }
            result.setText(sb.toString());
        };

        String[] presets = {"This month", "Last month", "Last 7 days",
                "Last 30 days", "All time"};
        for (final String preset : presets) {
            Button b = actionButton(preset, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            lp.setMargins(0, dp(4), 0, 0);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                Calendar c = Calendar.getInstance();
                if (preset.equals("This month")) {
                    c.set(Calendar.DAY_OF_MONTH, 1);
                    range[0] = startOfDay(c);
                    range[1] = startOfDay(Calendar.getInstance());
                } else if (preset.equals("Last month")) {
                    c.set(Calendar.DAY_OF_MONTH, 1);
                    c.add(Calendar.MONTH, -1);
                    range[0] = startOfDay(c);
                    c.set(Calendar.DAY_OF_MONTH,
                            c.getActualMaximum(Calendar.DAY_OF_MONTH));
                    range[1] = startOfDay(c);
                } else if (preset.equals("Last 7 days")) {
                    range[1] = startOfDay(c);
                    c.add(Calendar.DAY_OF_MONTH, -6);
                    range[0] = startOfDay(c);
                } else if (preset.equals("Last 30 days")) {
                    range[1] = startOfDay(c);
                    c.add(Calendar.DAY_OF_MONTH, -29);
                    range[0] = startOfDay(c);
                } else {
                    long earliest = System.currentTimeMillis();
                    for (Txn t : transactions) {
                        earliest = Math.min(earliest, t.dateMillis);
                    }
                    Calendar e = Calendar.getInstance();
                    e.setTimeInMillis(earliest);
                    range[0] = startOfDay(e);
                    range[1] = startOfDay(Calendar.getInstance());
                }
                refresh[0].run();
            });
            box.addView(b);
        }
        Button custom = actionButton("📅  Custom: date to date", true);
        LinearLayout.LayoutParams customLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        customLp.setMargins(0, dp(8), 0, dp(8));
        custom.setLayoutParams(customLp);
        custom.setOnClickListener(v -> {
            Calendar fromCal = Calendar.getInstance();
            fromCal.setTimeInMillis(range[0]);
            DatePickerDialog fromPicker = new DatePickerDialog(this,
                    (view, y, m, d) -> {
                        Calendar f = Calendar.getInstance();
                        f.set(y, m, d, 12, 0, 0);
                        range[0] = startOfDay(f);
                        Calendar toCal = Calendar.getInstance();
                        toCal.setTimeInMillis(range[1]);
                        DatePickerDialog toPicker = new DatePickerDialog(this,
                                (view2, y2, m2, d2) -> {
                                    Calendar t = Calendar.getInstance();
                                    t.set(y2, m2, d2, 12, 0, 0);
                                    range[1] = startOfDay(t);
                                    if (range[1] < range[0]) {
                                        long tmp = range[0];
                                        range[0] = range[1];
                                        range[1] = tmp;
                                    }
                                    refresh[0].run();
                                },
                                toCal.get(Calendar.YEAR),
                                toCal.get(Calendar.MONTH),
                                toCal.get(Calendar.DAY_OF_MONTH));
                        toPicker.getDatePicker().setMaxDate(
                                System.currentTimeMillis());
                        toPicker.setTitle("To date");
                        toPicker.show();
                    },
                    fromCal.get(Calendar.YEAR), fromCal.get(Calendar.MONTH),
                    fromCal.get(Calendar.DAY_OF_MONTH));
            fromPicker.getDatePicker().setMaxDate(System.currentTimeMillis());
            fromPicker.setTitle("From date");
            fromPicker.show();
        });
        box.addView(custom);
        box.addView(result);
        refresh[0].run();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("📊 Totals")
                .setView(scroll)
                .setPositiveButton("Close", null)
                .show();
    }

    private View progressBar(double fraction, int color) {
        FrameLayout trackLayout = new FrameLayout(this);
        trackLayout.setBackground(rounded(track(), 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(9));
        lp.setMargins(0, dp(8), 0, dp(4));
        trackLayout.setLayoutParams(lp);
        View fill = new View(this);
        fill.setBackground(rounded(color, 6));
        trackLayout.addView(fill, new FrameLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT));
        final double f = Math.min(1.0, Math.max(0.0, fraction));
        trackLayout.post(() -> {
            int target = (int) (trackLayout.getWidth() * f);
            if (f > 0) target = Math.max(target, dp(10));
            final int finalTarget = target;
            ValueAnimator grow = ValueAnimator.ofInt(0, finalTarget);
            grow.setDuration(750);
            grow.setInterpolator(new DecelerateInterpolator(1.8f));
            grow.addUpdateListener(animation -> fill.setLayoutParams(
                    new FrameLayout.LayoutParams(
                            (Integer) animation.getAnimatedValue(),
                            ViewGroup.LayoutParams.MATCH_PARENT)));
            grow.start();
        });
        return trackLayout;
    }

    private View legendRow(Category cat, String value, double fraction) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(0, dp(6), 0, dp(6));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(cat == null ? Color.GRAY : cat.color);
        dot.setBackground(circle);
        dot.setLayoutParams(new LinearLayout.LayoutParams(dp(10), dp(10)));
        row.addView(dot);
        TextView name = label("  " + (cat == null ? "Unknown"
                : cat.emoji + " " + cat.name), 15, text(), false);
        name.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(name);
        row.addView(label(value, 15, text(), true));
        wrapper.addView(row);
        wrapper.addView(progressBar(fraction,
                cat == null ? Color.GRAY : cat.color));
        return wrapper;
    }

    private View barRow(String name, double fraction, String value, int color) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(6));
        TextView nameView = label(name, 14, subText(), false);
        nameView.setLayoutParams(new LinearLayout.LayoutParams(dp(44),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(nameView);
        FrameLayout trackLayout = new FrameLayout(this);
        trackLayout.setBackground(rounded(track(), 6));
        trackLayout.setLayoutParams(new LinearLayout.LayoutParams(
                0, dp(16), 1f));
        View fill = new View(this);
        fill.setBackground(rounded(color, 6));
        FrameLayout.LayoutParams fillLp = new FrameLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT);
        // Width is set after layout via a posted runnable using fraction.
        trackLayout.addView(fill, fillLp);
        final double f = Math.min(1.0, Math.max(0.0, fraction));
        trackLayout.post(() -> {
            int width = (int) (trackLayout.getWidth() * f);
            fill.setLayoutParams(new FrameLayout.LayoutParams(
                    Math.max(width, f > 0 ? dp(8) : 0),
                    ViewGroup.LayoutParams.MATCH_PARENT));
        });
        row.addView(trackLayout);
        TextView valueView = label("  " + value, 14, text(), true);
        row.addView(valueView);
        return row;
    }

    private View txnRow(final Txn txn) {
        Category cat = categoryById(txn.categoryId);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(9), 0, dp(9));

        TextView emoji = label(cat == null ? "🏷️" : cat.emoji, 22, text(), false);
        emoji.setGravity(Gravity.CENTER);
        GradientDrawable tile = new GradientDrawable();
        tile.setCornerRadius(dp(14));
        int base = cat == null ? Color.GRAY : cat.color;
        tile.setColor(Color.argb(34, Color.red(base), Color.green(base),
                Color.blue(base)));
        emoji.setBackground(tile);
        emoji.setLayoutParams(new LinearLayout.LayoutParams(dp(46), dp(46)));
        row.addView(emoji);

        LinearLayout middle = new LinearLayout(this);
        middle.setOrientation(LinearLayout.VERTICAL);
        middle.setPadding(dp(12), 0, dp(8), 0);
        middle.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        middle.addView(label(categoryName(txn.categoryId), 16, text(), false));
        middle.addView(label((txn.notes.isEmpty() ? "" : txn.notes + " • ")
                + dateLabel(txn.dateMillis), 13, subText(), false));
        row.addView(middle);

        row.addView(label("- " + rupees(txn.amount), 16, text(), true));
        row.setOnClickListener(v -> showExpenseDialog(txn));
        row.setOnLongClickListener(v -> {
            confirmDelete(txn);
            return true;
        });
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.addView(row);
        View divider = new View(this);
        divider.setBackgroundColor(border());
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        dividerLp.setMargins(dp(58), 0, 0, 0);
        divider.setLayoutParams(dividerLp);
        wrapper.addView(divider);
        return wrapper;
    }

    /** Donut chart drawn with arcs, one slice per category. */
    static class DonutView extends View {
        private final List<Map.Entry<Long, Double>> entries;
        private final MainActivity host;
        private float progress = 0f;

        void animateIn() {
            ValueAnimator sweep = ValueAnimator.ofFloat(0f, 1f);
            sweep.setDuration(900);
            sweep.setInterpolator(new DecelerateInterpolator(1.8f));
            sweep.addUpdateListener(animation -> {
                progress = (Float) animation.getAnimatedValue();
                invalidate();
            });
            sweep.start();
        }

        DonutView(Context context, List<Map.Entry<Long, Double>> entries,
                  MainActivity host) {
            super(context);
            this.entries = entries;
            this.host = host;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            double total = 0;
            for (Map.Entry<Long, Double> e : entries) total += e.getValue();
            if (total <= 0) return;
            float stroke = host.dp(34);
            float pad = stroke / 2 + host.dp(4);
            RectF rect = new RectF(pad, pad, getWidth() - pad, getHeight() - pad);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            float start = -90f;
            for (Map.Entry<Long, Double> e : entries) {
                float sweep = (float) (e.getValue() / total * 360.0) * progress;
                Category cat = host.categoryById(e.getKey());
                paint.setColor(cat == null ? Color.GRAY : cat.color);
                canvas.drawArc(rect, start + 1.5f, Math.max(0f, sweep - 3f),
                        false, paint);
                start += sweep;
            }
            Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            textPaint.setColor(host.text());
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            String centerText = rupees(total);
            textPaint.setTextSize(host.dp(centerText.length() > 9 ? 15 : 20));
            canvas.drawText(centerText, getWidth() / 2f,
                    getHeight() / 2f + host.dp(7), textPaint);
        }
    }

    // ---------------------------------------------------------------- history
    private String dayKey(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
                .format(new java.util.Date(millis));
    }

    private void showDayNoteDialog(final long dayMillis) {
        final EditText input = new EditText(this);
        input.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        styleInput(input);
        input.setHint("Note for this day (e.g. College leave)");
        String existing = dayNotes.get(dayKey(dayMillis));
        if (existing != null) input.setText(existing);
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(input);
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle("Note — " + dateLabel(dayMillis))
                .setView(wrapper)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    String note = input.getText().toString().trim();
                    if (note.isEmpty()) {
                        dayNotes.remove(dayKey(dayMillis));
                    } else {
                        dayNotes.put(dayKey(dayMillis), note);
                    }
                    persist();
                    render();
                });
        if (existing != null) {
            builder.setNeutralButton("Delete note", (dialog, which) -> {
                dayNotes.remove(dayKey(dayMillis));
                persist();
                render();
            });
        }
        builder.show();
    }

    private View historyToggle() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button listButton = actionButton("List", !historyCalendar);
        listButton.setLayoutParams(new LinearLayout.LayoutParams(
                0, dp(50), 1f));
        listButton.setOnClickListener(v -> {
            historyCalendar = false;
            render();
        });
        row.addView(listButton);
        Button calendarButton = actionButton("Calendar", historyCalendar);
        LinearLayout.LayoutParams calLp = new LinearLayout.LayoutParams(
                0, dp(50), 1f);
        calLp.setMargins(dp(8), 0, 0, 0);
        calendarButton.setLayoutParams(calLp);
        calendarButton.setOnClickListener(v -> {
            historyCalendar = true;
            render();
        });
        row.addView(calendarButton);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.setMargins(0, 0, 0, dp(14));
        row.setLayoutParams(rowLp);
        return row;
    }

    private void renderHistoryCalendar() {
        contentRoot.addView(monthNavRow());
        LinearLayout calendarCard = cardLayout();
        calendarCard.addView(label("Smart Calendar", 17, text(), true));
        TextView hint = label("Tap a day to see its expenses",
                13, subText(), false);
        hint.setPadding(0, dp(2), 0, dp(10));
        calendarCard.addView(hint);
        calendarCard.addView(calendarGrid(true));
        Button todayButton = actionButton("Today", false);
        LinearLayout.LayoutParams todayLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        todayLp.setMargins(0, dp(12), 0, 0);
        todayButton.setLayoutParams(todayLp);
        todayButton.setOnClickListener(v -> {
            Calendar now = Calendar.getInstance();
            viewedYear = now.get(Calendar.YEAR);
            viewedMonth = now.get(Calendar.MONTH);
            selectedDayMillis = startOfDay(now);
            scrollToDayCard = true;
            render();
        });
        calendarCard.addView(todayButton);
        contentRoot.addView(calendarCard);
        contentRoot.addView(calendarInsightsCard());

        long dayMillis = selectedDayMillis > 0
                ? selectedDayMillis : System.currentTimeMillis();
        Calendar dayStart = Calendar.getInstance();
        dayStart.setTimeInMillis(dayMillis);
        long start = startOfDay(dayStart);
        long end = start + 24L * 60 * 60 * 1000;
        LinearLayout dayCard = cardLayout();
        dayCardView = dayCard;
        dayCard.addView(label(dateLabel(start), 17, text(), true));
        double dayTotal = 0;
        int count = 0;
        for (Txn t : transactions) {
            if (t.dateMillis >= start && t.dateMillis < end) {
                dayCard.addView(txnRow(t));
                dayTotal += t.amount;
                count++;
            }
        }
        TextView daySummary = label(count == 0
                        ? "No expenses this day. Nice, a no-spend day ✓"
                        : "Total: " + rupees(dayTotal),
                15, subText(), false);
        daySummary.setPadding(0, dp(8), 0, dp(12));
        dayCard.addView(daySummary);
        String existingNote = dayNotes.get(dayKey(start));
        if (existingNote != null && !existingNote.isEmpty()) {
            TextView noteView = label("📝  " + existingNote, 15, text(), false);
            noteView.setPadding(0, 0, 0, dp(12));
            dayCard.addView(noteView);
        }
        Button noteButton = actionButton(existingNote == null
                ? "📝  Add note for this day" : "📝  Edit note", false);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        noteLp.setMargins(0, 0, 0, dp(10));
        noteButton.setLayoutParams(noteLp);
        noteButton.setOnClickListener(v -> showDayNoteDialog(start));
        dayCard.addView(noteButton);
        Button addOnDate = actionButton(
                "➕  Add expense on " + dateLabel(start), true);
        addOnDate.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        addOnDate.setOnClickListener(v -> {
            presetDateMillis = start + 12L * 60 * 60 * 1000;
            showExpenseDialog(null);
        });
        dayCard.addView(addOnDate);
        contentRoot.addView(dayCard);
        if (scrollToDayCard) {
            scrollToDayCard = false;
            contentRoot.post(() -> {
                if (mainScroll != null && dayCardView != null) {
                    mainScroll.smoothScrollTo(0,
                            Math.max(0, dayCardView.getTop() - dp(12)));
                }
            });
        }
    }

    private void renderHistory() {
        contentRoot.addView(historyToggle());
        if (historyCalendar) {
            renderHistoryCalendar();
            return;
        }
        LinearLayout card = cardLayout();
        card.addView(label("All expenses", 17, text(), true));
        TextView hint = label("Tap to edit • Long-press to delete",
                13, subText(), false);
        hint.setPadding(0, dp(2), 0, dp(10));
        card.addView(hint);

        EditText search = new EditText(this);
        search.setHint("Search notes, category, amount...");
        search.setText(searchQuery);
        search.setTextColor(text());
        search.setHintTextColor(subText());
        search.setBackground(rounded(track(), 12));
        search.setPadding(dp(14), dp(10), dp(14), dp(10));
        search.setSingleLine(true);
        card.addView(search);

        Spinner filter = new Spinner(this);
        List<String> filterNames = new ArrayList<>();
        filterNames.add("All categories");
        for (Category cat : categories) filterNames.add(cat.emoji + " " + cat.name);
        filter.setAdapter(spinnerAdapter(filterNames, text()));
        filter.setBackground(rounded(track(), 12));
        filter.setPadding(dp(10), dp(6), dp(10), dp(6));
        int selected = 0;
        for (int i = 0; i < categories.size(); i++) {
            if (categories.get(i).id == filterCategoryId) selected = i + 1;
        }
        filter.setSelection(selected);
        LinearLayout.LayoutParams filterLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        filterLp.setMargins(0, dp(10), 0, dp(6));
        filter.setLayoutParams(filterLp);
        card.addView(filter);

        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(listBox);
        contentRoot.addView(card);

        Runnable refreshList = () -> {
            listBox.removeAllViews();
            String q = searchQuery.toLowerCase(Locale.ENGLISH);
            double total = 0;
            int count = 0;
            for (Txn t : transactions) {
                if (filterCategoryId != 0 && t.categoryId != filterCategoryId) continue;
                if (!q.isEmpty()
                        && !t.notes.toLowerCase(Locale.ENGLISH).contains(q)
                        && !categoryName(t.categoryId).toLowerCase(Locale.ENGLISH).contains(q)
                        && !String.valueOf(t.amount).contains(q)) {
                    continue;
                }
                total += t.amount;
                count++;
                listBox.addView(txnRow(t));
            }
            TextView summary = label(count + (count == 1 ? " expense" : " expenses")
                    + "  •  " + rupees(total), 15, text(), true);
            summary.setPadding(0, dp(10), 0, 0);
            listBox.addView(summary);
            if (count == 0) {
                TextView none = label("No expenses match.", 15, subText(), false);
                none.setPadding(0, dp(8), 0, 0);
                listBox.addView(none);
            }
        };
        refreshList.run();

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override
            public void afterTextChanged(Editable s) {
                searchQuery = s.toString().trim();
                refreshList.run();
            }
        });
        filter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view,
                                       int position, long id) {
                long newFilter = position == 0 ? 0 : categories.get(position - 1).id;
                if (newFilter != filterCategoryId) {
                    filterCategoryId = newFilter;
                    refreshList.run();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });
    }

    // ------------------------------------------------------------- add / edit
    private void showExpenseDialog(final Txn existing) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);

        final EditText amountInput = new EditText(this);
        amountInput.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        styleInput(amountInput);
        amountInput.setHint("Amount, or 12+78+12");
        amountInput.setInputType(InputType.TYPE_CLASS_PHONE);
        amountInput.setTextSize(22);
        if (existing != null) {
            amountInput.setText(existing.amount == Math.floor(existing.amount)
                    ? String.valueOf((long) existing.amount)
                    : String.valueOf(existing.amount));
        }
        form.addView(amountInput);
        final TextView amountTotal = label("", 15, primary(), true);
        amountTotal.setPadding(dp(4), dp(6), 0, 0);
        form.addView(amountTotal);
        Button addAnother = actionButton("➕  Add another spend", false);
        LinearLayout.LayoutParams addAnotherLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        addAnotherLp.setMargins(0, dp(8), 0, 0);
        addAnother.setLayoutParams(addAnotherLp);
        addAnother.setOnClickListener(v -> {
            String current = amountInput.getText().toString().trim();
            if (!current.isEmpty() && !current.endsWith("+")) {
                amountInput.setText(current + "+");
            }
            amountInput.requestFocus();
            amountInput.setSelection(amountInput.getText().length());
        });
        form.addView(addAnother);
        amountInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                String raw = s.toString().trim();
                double total = parseAmountExpression(raw);
                boolean isExpression = raw.contains("+") || raw.contains("-")
                        || raw.contains("*") || raw.contains("/");
                amountTotal.setText(isExpression && total > 0
                        ? "= " + rupees(total) + "  (one entry)"
                        : "");
            }
        });

        // Quick amount chips
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, dp(6), 0, dp(6));
        for (final int quick : new int[]{20, 50, 100, 200, 500}) {
            Button chip = actionButton("₹" + quick, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(2), 0, dp(2), 0);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                String current = amountInput.getText().toString().trim();
                if (current.endsWith("+") || current.endsWith("-")) {
                    amountInput.setText(current + quick);
                } else if (current.contains("+") || current.contains("-")) {
                    amountInput.setText(current + "+" + quick);
                } else {
                    amountInput.setText(String.valueOf(quick));
                }
                amountInput.setSelection(amountInput.getText().length());
            });
            chips.addView(chip);
        }
        form.addView(chips);

        final EditText notesInput = new EditText(this);
        notesInput.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        styleInput(notesInput);
        notesInput.setHint("Notes (e.g. Lunch at canteen)");
        if (existing != null) notesInput.setText(existing.notes);
        form.addView(notesInput);

        final Spinner categorySpinner = new Spinner(this);
        List<String> names = new ArrayList<>();
        for (Category cat : categories) names.add(cat.emoji + "  " + cat.name);
        categorySpinner.setAdapter(spinnerAdapter(names, Color.BLACK));
        int initialCategory = 0;
        if (existing != null) {
            for (int i = 0; i < categories.size(); i++) {
                if (categories.get(i).id == existing.categoryId) initialCategory = i;
            }
        }
        categorySpinner.setSelection(initialCategory);
        form.addView(categorySpinner);

        final boolean[] categoryTouched = {existing != null};
        final boolean[] suppressTouch = {false};
        // The spinner fires onItemSelected once when the dialog opens;
        // that is not the user touching it, so ignore the first callback
        // or auto-suggestion from notes would never run.
        final boolean[] firstCallback = {true};
        categorySpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view,
                                       int position, long id) {
                if (firstCallback[0]) {
                    firstCallback[0] = false;
                    return;
                }
                if (!suppressTouch[0]) categoryTouched[0] = true;
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });
        notesInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override
            public void afterTextChanged(Editable s) {
                if (categoryTouched[0]) return;
                long suggested = suggestCategoryId(s.toString());
                if (suggested == 0) return;
                for (int i = 0; i < categories.size(); i++) {
                    if (categories.get(i).id == suggested
                            && categorySpinner.getSelectedItemPosition() != i) {
                        suppressTouch[0] = true;
                        categorySpinner.setSelection(i);
                        categorySpinner.post(() -> suppressTouch[0] = false);
                    }
                }
            }
        });

        final Calendar chosenDate = Calendar.getInstance();
        if (existing != null) {
            chosenDate.setTimeInMillis(existing.dateMillis);
        } else if (presetDateMillis > 0) {
            chosenDate.setTimeInMillis(presetDateMillis);
        }
        final Button dateButton = actionButton(
                "📅  " + dateLabel(chosenDate.getTimeInMillis()), false);
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dateLp.setMargins(0, dp(10), 0, dp(4));
        dateButton.setLayoutParams(dateLp);
        dateButton.setOnClickListener(v -> {
            DatePickerDialog picker = new DatePickerDialog(this,
                    (view, year, month, day) -> {
                        chosenDate.set(year, month, day);
                        dateButton.setText("📅  "
                                + dateLabel(chosenDate.getTimeInMillis()));
                    },
                    chosenDate.get(Calendar.YEAR),
                    chosenDate.get(Calendar.MONTH),
                    chosenDate.get(Calendar.DAY_OF_MONTH));
            picker.getDatePicker().setMaxDate(System.currentTimeMillis());
            picker.show();
        });
        form.addView(dateButton);

        ScrollView formScroll = new ScrollView(this);
        formScroll.addView(form);
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Add Expense" : "Edit Expense")
                .setView(formScroll)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(existing == null ? "Add" : "Save", null);
        if (existing != null) {
            builder.setNeutralButton("Delete", (dialog, which) -> confirmDelete(existing));
        }
        final AlertDialog dialog = builder.create();
        final boolean[] saving = {false};
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    if (saving[0]) return;
                    String rawAmount = amountInput.getText().toString().trim();
                    double amount = parseAmountExpression(rawAmount);
                    if (amount <= 0 || Double.isNaN(amount)
                            || Double.isInfinite(amount)) {
                        Toast.makeText(this, "Enter an amount greater than ₹0",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (isFutureDay(chosenDate.getTimeInMillis())) {
                        Toast.makeText(this,
                                "Future expenses can't be added. "
                                        + "Pick today or an earlier date.",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    int catIndex = categorySpinner.getSelectedItemPosition();
                    if (catIndex < 0 || catIndex >= categories.size()) return;
                    long categoryId = categories.get(catIndex).id;
                    String notes = notesInput.getText().toString().trim();
                    boolean isExpression = rawAmount.contains("+")
                            || rawAmount.contains("-") || rawAmount.contains("*")
                            || rawAmount.contains("/");
                    if (isExpression) {
                        String breakdown = rawAmount.replace(" ", "")
                                .replace("+", " + ").replace("-", " - ");
                        notes = notes.isEmpty() || isBreakdown(notes)
                                ? breakdown
                                : notes + " (" + breakdown + ")";
                    }
                    Txn sameDayCat = null;
                    if (existing == null && isExpression) {
                        Calendar dc = Calendar.getInstance();
                        dc.setTimeInMillis(chosenDate.getTimeInMillis());
                        long ds = startOfDay(dc);
                        for (Txn t : transactions) {
                            if (t.categoryId == categoryId
                                    && t.dateMillis >= ds
                                    && t.dateMillis < ds + 24L * 60 * 60 * 1000) {
                                sameDayCat = t;
                                break;
                            }
                        }
                    }
                    if (sameDayCat != null) {
                        final Txn target = sameDayCat;
                        final double finalAmount = amount;
                        final long finalCategoryId = categoryId;
                        final String finalNotes = notes;
                        new AlertDialog.Builder(this)
                                .setTitle(categoryName(categoryId)
                                        + " already has "
                                        + rupees(target.amount) + " this day")
                                .setMessage("Your sum " + rawAmount + " = "
                                        + rupees(amount) + ".\n\n"
                                        + "Is your sum the full total for the day, "
                                        + "or should it be added on top of "
                                        + rupees(target.amount) + "?")
                                .setPositiveButton("Full total: "
                                        + rupees(amount), (d2, w2) -> {
                                    saveTransaction(0,
                                            chosenDate.getTimeInMillis(),
                                            finalAmount, finalCategoryId,
                                            finalNotes, true);
                                    dialog.dismiss();
                                })
                                .setNegativeButton("Add on top: "
                                        + rupees(target.amount + amount),
                                        (d2, w2) -> {
                                    saveTransaction(0,
                                            chosenDate.getTimeInMillis(),
                                            finalAmount, finalCategoryId,
                                            finalNotes, false);
                                    dialog.dismiss();
                                })
                                .setNeutralButton("Cancel", null)
                                .show();
                        return;
                    }
                    saving[0] = true;
                    saveTransaction(existing == null ? 0 : existing.id,
                            chosenDate.getTimeInMillis(), amount, categoryId, notes);
                    dialog.dismiss();
                }));
        dialog.show();
    }

    /** Merges same-day same-category duplicates into one entry. */
    private boolean consolidateDuplicates() {
        boolean changed = false;
        Map<String, Txn> seen = new HashMap<>();
        List<Txn> merged = new ArrayList<>();
        for (Txn txn : transactions) {
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(txn.dateMillis);
            String key = dayKey(txn.dateMillis) + "|" + txn.categoryId;
            Txn existing = seen.get(key);
            if (existing == null) {
                seen.put(key, txn);
                merged.add(txn);
            } else {
                if (isBreakdown(existing.notes)) {
                    existing.notes = existing.notes + " + "
                            + trimAmount(txn.amount);
                } else if (!txn.notes.isEmpty()
                        && !existing.notes.contains(txn.notes)) {
                    existing.notes = existing.notes.isEmpty() ? txn.notes
                            : existing.notes + " + " + txn.notes;
                }
                existing.amount += txn.amount;
                changed = true;
            }
        }
        if (changed) transactions = merged;
        return changed;
    }

    private void saveTransaction(long id, long dateMillis, double amount,
                                 long categoryId, String notes) {
        saveTransaction(id, dateMillis, amount, categoryId, notes, false);
    }

    private void saveTransaction(long id, long dateMillis, double amount,
                                 long categoryId, String notes,
                                 boolean replaceExisting) {
        // Same day + same category merges into one entry (amounts add up),
        // instead of creating a separate entry.
        Calendar dayCal = Calendar.getInstance();
        dayCal.setTimeInMillis(dateMillis);
        long dayStart = startOfDay(dayCal);
        Txn mergeTarget = null;
        for (Txn txn : transactions) {
            if (txn.id != id && txn.categoryId == categoryId
                    && txn.dateMillis >= dayStart
                    && txn.dateMillis < dayStart + 24L * 60 * 60 * 1000) {
                mergeTarget = txn;
                break;
            }
        }
        String toast;
        if (mergeTarget != null && replaceExisting) {
            mergeTarget.amount = amount;
            mergeTarget.notes = notes;
            toast = "Updated " + categoryName(categoryId) + ": "
                    + rupees(amount) + " (full total)";
        } else if (mergeTarget != null) {
            String breakdown = isBreakdown(mergeTarget.notes)
                    ? mergeTarget.notes + " + " + trimAmount(amount)
                    : trimAmount(mergeTarget.amount) + " + "
                    + trimAmount(amount);
            mergeTarget.amount += amount;
            if (notes.isEmpty() || isBreakdown(notes)) {
                mergeTarget.notes = breakdown;
            } else if (mergeTarget.notes.isEmpty()
                    || isBreakdown(mergeTarget.notes)) {
                mergeTarget.notes = notes + " (" + breakdown + ")";
            } else {
                mergeTarget.notes = mergeTarget.notes + " + " + notes
                        + " (" + breakdown + ")";
            }
            if (id != 0) transactions.removeIf(t -> t.id == id);
            toast = "Updated " + categoryName(categoryId) + ": "
                    + rupees(mergeTarget.amount);
        } else if (id == 0) {
            Txn txn = new Txn();
            txn.id = nextId(false);
            txn.dateMillis = dateMillis;
            txn.amount = amount;
            txn.categoryId = categoryId;
            txn.notes = notes;
            transactions.add(txn);
            toast = "Saved " + rupees(amount);
        } else {
            for (Txn txn : transactions) {
                if (txn.id == id) {
                    txn.dateMillis = dateMillis;
                    txn.amount = amount;
                    txn.categoryId = categoryId;
                    txn.notes = notes;
                }
            }
            toast = "Saved " + rupees(amount);
        }
        learnFromNotes(notes, categoryId);
        persist();
        Toast.makeText(this, toast, Toast.LENGTH_SHORT).show();
        reload();
    }

    private double breakdownSum(String notes) {
        double sum = 0;
        for (String part : notes.split("\\+")) {
            try {
                sum += Double.parseDouble(part.trim());
            } catch (NumberFormatException ignored) {
                return -1;
            }
        }
        return sum;
    }

    private boolean isBreakdown(String notes) {
        return notes != null && notes.matches(
                "[0-9]+(\\.[0-9]+)?( \\+ [0-9]+(\\.[0-9]+)?)+");
    }

    private String trimAmount(double value) {
        return value == Math.floor(value)
                ? String.valueOf((long) value) : String.valueOf(value);
    }

    private void confirmDelete(final Txn txn) {
        new AlertDialog.Builder(this)
                .setTitle("Delete this expense?")
                .setMessage(rupees(txn.amount) + " • "
                        + categoryName(txn.categoryId)
                        + (txn.notes.isEmpty() ? "" : " • " + txn.notes))
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    transactions.removeIf(t -> t.id == txn.id);
                    persist();
                    Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show();
                    reload();
                })
                .show();
    }

    // --------------------------------------------------- auto-categorisation
    private static final Map<String, String[]> BUILT_IN_HINTS = new LinkedHashMap<>();
    static {
        BUILT_IN_HINTS.put("bus", new String[]{"bus", "metro", "train", "ticket", "pass"});
        BUILT_IN_HINTS.put("food", new String[]{"food", "lunch", "dinner", "breakfast",
                "snack", "canteen", "chai", "coffee", "pizza", "burger", "zomato",
                "swiggy", "mess", "juice"});
        BUILT_IN_HINTS.put("petrol", new String[]{"petrol", "diesel", "fuel", "auto",
                "cab", "uber", "ola", "rapido", "bike", "scooter"});
        BUILT_IN_HINTS.put("college", new String[]{"book", "fees", "exam", "xerox",
                "print", "stationery", "notebook", "course", "lab", "college"});
        BUILT_IN_HINTS.put("clothing", new String[]{"shirt", "jeans", "shoes",
                "clothes", "kurta", "haircut", "salon", "soap", "shampoo"});
        BUILT_IN_HINTS.put("special", new String[]{"gift", "movie", "trip", "party",
                "birthday", "concert"});
    }

    private List<String> wordsOf(String notes) {
        List<String> words = new ArrayList<>();
        for (String word : notes.toLowerCase(Locale.ENGLISH).split("[^a-z]+")) {
            if (word.length() >= 3) words.add(word);
        }
        return words;
    }

    private long suggestCategoryId(String notes) {
        List<String> words = wordsOf(notes);
        if (words.isEmpty()) return 0;
        Map<Long, Integer> scores = new HashMap<>();
        for (String word : words) {
            Long learned = learnedKeywords.get(word);
            if (learned != null) {
                Integer s = scores.get(learned);
                scores.put(learned, (s == null ? 0 : s) + 3);
            }
        }
        for (Category cat : categories) {
            String name = cat.name.toLowerCase(Locale.ENGLISH);
            for (Map.Entry<String, String[]> hint : BUILT_IN_HINTS.entrySet()) {
                if (!name.contains(hint.getKey())) continue;
                for (String word : words) {
                    for (String keyword : hint.getValue()) {
                        if (keyword.equals(word)) {
                            Integer s = scores.get(cat.id);
                            scores.put(cat.id, (s == null ? 0 : s) + 1);
                        }
                    }
                }
            }
        }
        long bestId = 0;
        int bestScore = 0;
        for (Map.Entry<Long, Integer> entry : scores.entrySet()) {
            if (entry.getValue() > bestScore) {
                bestScore = entry.getValue();
                bestId = entry.getKey();
            }
        }
        return bestId;
    }

    private void learnFromNotes(String notes, long categoryId) {
        int learned = 0;
        for (String word : wordsOf(notes)) {
            if (learned++ >= 5) break;
            learnedKeywords.put(word, categoryId);
        }
    }

    // ----------------------------------------------------------------- ask AI
    private void renderAskAi() {
        LinearLayout card = cardLayout();
        card.addView(label("Ask about your spending", 17, text(), true));
        TextView hint = label("Works offline, using only your saved expenses.",
                13, subText(), false);
        hint.setPadding(0, dp(2), 0, dp(12));
        card.addView(hint);

        final EditText question = new EditText(this);
        question.setHint("e.g. How much did I spend on food last month?");
        question.setTextColor(text());
        question.setHintTextColor(subText());
        question.setBackground(rounded(track(), 12));
        question.setPadding(dp(14), dp(10), dp(14), dp(10));
        card.addView(question);

        final TextView answer = label("", 16, text(), false);
        answer.setPadding(0, dp(14), 0, dp(6));

        Button ask = actionButton("Ask", true);
        LinearLayout.LayoutParams askLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        askLp.setMargins(0, dp(12), 0, 0);
        ask.setLayoutParams(askLp);
        ask.setOnClickListener(v -> answer.setText(
                answerQuestion(question.getText().toString())));
        card.addView(ask);
        card.addView(answer);
        contentRoot.addView(card);

        LinearLayout suggestions = cardLayout();
        suggestions.addView(label("Try asking", 16, text(), true));
        String[] examples = {
                "How much did I spend on food this month?",
                "What is my biggest expense?",
                "Am I over budget?",
                "Which category do I spend the most on?",
                "How much did I spend this week?",
        };
        for (final String example : examples) {
            Button button = actionButton(example, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(8), 0, 0);
            button.setLayoutParams(lp);
            button.setOnClickListener(v -> {
                question.setText(example);
                answer.setText(answerQuestion(example));
            });
            suggestions.addView(button);
        }
        contentRoot.addView(suggestions);
    }

    private String weeklyInsight() {
        if (transactions.isEmpty()) {
            return "Log a few expenses and I will summarise your week here.";
        }
        long now = System.currentTimeMillis();
        long day = 24L * 60 * 60 * 1000;
        double thisWeek = 0;
        double lastWeek = 0;
        Map<Long, Double> byCategory = new HashMap<>();
        for (Txn t : transactions) {
            if (t.dateMillis > now - 7 * day && t.dateMillis <= now + day) {
                thisWeek += t.amount;
                Double current = byCategory.get(t.categoryId);
                byCategory.put(t.categoryId,
                        (current == null ? 0 : current) + t.amount);
            } else if (t.dateMillis > now - 14 * day
                    && t.dateMillis <= now - 7 * day) {
                lastWeek += t.amount;
            }
        }
        StringBuilder out = new StringBuilder();
        out.append("You spent ").append(rupees(thisWeek))
                .append(" in the last 7 days");
        if (lastWeek > 0) {
            long change = Math.round((thisWeek - lastWeek) / lastWeek * 100);
            if (Math.abs(change) < 1) {
                out.append(", about the same as the week before.");
            } else if (change > 0) {
                out.append(", ").append(change)
                        .append("% more than the week before.");
            } else {
                out.append(", ").append(Math.abs(change))
                        .append("% less than the week before. Nice.");
            }
        } else {
            out.append(".");
        }
        long topId = 0;
        double topAmount = 0;
        for (Map.Entry<Long, Double> entry : byCategory.entrySet()) {
            if (entry.getValue() > topAmount) {
                topAmount = entry.getValue();
                topId = entry.getKey();
            }
        }
        if (topId != 0) {
            out.append(" Biggest category: ").append(categoryName(topId))
                    .append(" at ").append(rupees(topAmount)).append(".");
        }
        for (Category cat : categories) {
            if (cat.budget <= 0) continue;
            double spent = spentThisMonth(cat.id);
            if (spent > cat.budget) {
                out.append(" ⚠ ").append(cat.name).append(" is over its ")
                        .append(rupees(cat.budget)).append(" budget by ")
                        .append(rupees(spent - cat.budget)).append(".");
            }
        }
        return out.toString();
    }

    private Category matchCategory(String q) {
        for (Category cat : categories) {
            String name = cat.name.toLowerCase(Locale.ENGLISH);
            if (q.contains(name)) return cat;
            for (String word : name.split("[^a-z]+")) {
                if (word.length() > 3 && !word.equals("others")
                        && !word.equals("time") && q.contains(word)) {
                    return cat;
                }
            }
        }
        String[][] synonyms = {
                {"bus", "bus"}, {"food", "food"}, {"lunch", "food"},
                {"dinner", "food"}, {"canteen", "food"}, {"chai", "food"},
                {"petrol", "petrol"}, {"fuel", "petrol"}, {"auto", "petrol"},
                {"cab", "petrol"}, {"transport", "petrol"},
                {"college", "college"}, {"book", "college"},
                {"fees", "college"}, {"cloth", "clothing"},
                {"shirt", "clothing"}, {"special", "special"},
                {"gift", "special"}, {"movie", "special"},
        };
        for (String[] pair : synonyms) {
            if (q.contains(pair[0])) {
                for (Category cat : categories) {
                    if (cat.name.toLowerCase(Locale.ENGLISH).contains(pair[1])) {
                        return cat;
                    }
                }
            }
        }
        return null;
    }

    private int monthNameIn(String q) {
        String[] months = {"january", "february", "march", "april", "may",
                "june", "july", "august", "september", "october",
                "november", "december"};
        for (int i = 0; i < months.length; i++) {
            if (q.contains(months[i])
                    || q.contains(months[i].substring(0, 3) + " ")) {
                return i;
            }
        }
        return -1;
    }

    private long earliestDay() {
        long earliest = System.currentTimeMillis();
        for (Txn t : transactions) earliest = Math.min(earliest, t.dateMillis);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(earliest);
        return startOfDay(c);
    }

    private String answerQuestion(String rawQuestion) {
        String q = rawQuestion.toLowerCase(Locale.ENGLISH).trim();
        if (q.isEmpty()) return "Type a question first.";
        if (transactions.isEmpty()) {
            return "You have not logged any expenses yet. Add your first one "
                    + "with the + button.";
        }

        Calendar now = Calendar.getInstance();
        long start;
        long end;
        String periodLabel;
        if (q.contains("last month")) {
            Calendar c = Calendar.getInstance();
            c.set(Calendar.DAY_OF_MONTH, 1);
            end = startOfDay(c);
            c.add(Calendar.MONTH, -1);
            start = startOfDay(c);
            periodLabel = "last month";
        } else if (q.contains("this month")) {
            Calendar c = Calendar.getInstance();
            c.set(Calendar.DAY_OF_MONTH, 1);
            start = startOfDay(c);
            c.add(Calendar.MONTH, 1);
            end = startOfDay(c);
            periodLabel = "this month";
        } else if (q.contains("last week")) {
            long day = 24L * 60 * 60 * 1000;
            end = startOfDay(now) - 6 * day;
            start = end - 7 * day;
            periodLabel = "last week";
        } else if (q.contains("week")) {
            long day = 24L * 60 * 60 * 1000;
            start = startOfDay(now) - 6 * day;
            end = startOfDay(now) + day;
            periodLabel = "this week";
        } else if (q.contains("yesterday")) {
            long day = 24L * 60 * 60 * 1000;
            end = startOfDay(now);
            start = end - day;
            periodLabel = "yesterday";
        } else if (q.contains("today")) {
            long day = 24L * 60 * 60 * 1000;
            start = startOfDay(now);
            end = start + day;
            periodLabel = "today";
        } else if (monthNameIn(q) >= 0) {
            int month = monthNameIn(q);
            Calendar c = Calendar.getInstance();
            int year = c.get(Calendar.YEAR);
            if (month > c.get(Calendar.MONTH)) year--;
            c.set(year, month, 1);
            start = startOfDay(c);
            c.add(Calendar.MONTH, 1);
            end = Math.min(startOfDay(c),
                    startOfDay(now) + 24L * 60 * 60 * 1000);
            periodLabel = "in " + new SimpleDateFormat("MMMM yyyy",
                    Locale.ENGLISH).format(new java.util.Date(start));
        } else if (q.contains("total") || q.contains("all time")
                || q.contains("overall") || q.contains("so far")) {
            start = 0;
            end = Long.MAX_VALUE;
            periodLabel = "in total";
        } else if (matchCategory(q) != null || q.contains("biggest")
                || q.contains("largest") || q.contains("most")
                || q.contains("budget") || q.contains("average")) {
            start = 0;
            end = Long.MAX_VALUE;
            periodLabel = "in total";
        } else {
            return "I don't understand that yet, so I won't guess a number. "
                    + "Try: \"How much did I spend yesterday?\", "
                    + "\"Bus fare in November?\", "
                    + "\"Average per day this month?\", "
                    + "\"This month vs last month?\"";
        }

        Category category = matchCategory(q);
        List<Txn> scoped = new ArrayList<>();
        for (Txn t : transactions) {
            if (t.dateMillis >= start && t.dateMillis < end
                    && (category == null || t.categoryId == category.id)) {
                scoped.add(t);
            }
        }
        String scope = category == null ? periodLabel
                : "on " + category.name + " " + periodLabel;

        if (q.contains("vs") || q.contains("compare")
                || q.contains("than last")) {
            Calendar c = Calendar.getInstance();
            double thisMonth = totalInMonth(c.get(Calendar.YEAR),
                    c.get(Calendar.MONTH));
            c.add(Calendar.MONTH, -1);
            double lastMonth = totalInMonth(c.get(Calendar.YEAR),
                    c.get(Calendar.MONTH));
            double diff = thisMonth - lastMonth;
            return "This month: " + rupees(thisMonth)
                    + "\nLast month: " + rupees(lastMonth) + "\n"
                    + (diff > 0 ? rupees(diff) + " more this month."
                    : diff < 0 ? rupees(-diff) + " less this month."
                    : "Exactly the same.");
        }
        if (q.contains("average") || q.contains("per day")) {
            double total = 0;
            for (Txn t : scoped) total += t.amount;
            long dayMs = 24L * 60 * 60 * 1000;
            long from = start == 0 ? earliestDay() : start;
            long to = Math.min(end, startOfDay(now) + dayMs);
            long days = Math.max(1, (to - from) / dayMs);
            return "Average " + scope + ": " + rupees(total / days)
                    + " per day (" + rupees(total) + " over "
                    + days + " days).";
        }
        if (q.contains("budget")) {
            if (!budgetsEnabled) {
                return "Budgets are off. Turn them on in Settings "
                        + "if you want budget tracking.";
            }
            StringBuilder out = new StringBuilder("This month:\n");
            boolean any = false;
            if (overallBudget > 0 && category == null) {
                any = true;
                Calendar cal = Calendar.getInstance();
                double spent = totalInMonth(cal.get(Calendar.YEAR),
                        cal.get(Calendar.MONTH));
                double left = overallBudget - spent;
                out.append("• Overall: ").append(rupees(spent)).append(" of ")
                        .append(rupees(overallBudget)).append(" used, ")
                        .append(left >= 0 ? rupees(left) + " left"
                                : "over by " + rupees(-left))
                        .append("\n");
            }
            for (Category cat : categories) {
                if (cat.budget <= 0) continue;
                if (category != null && cat.id != category.id) continue;
                any = true;
                double spent = spentThisMonth(cat.id);
                double left = cat.budget - spent;
                out.append("• ").append(cat.name).append(": ")
                        .append(rupees(spent)).append(" of ")
                        .append(rupees(cat.budget)).append(" used, ")
                        .append(left >= 0 ? rupees(left) + " left"
                                : "over by " + rupees(-left))
                        .append("\n");
            }
            return any ? out.toString().trim()
                    : "No budgets are set yet. Add them in Settings.";
        }

        if (q.contains("biggest") || q.contains("largest")
                || q.contains("highest")) {
            if (scoped.isEmpty()) return "No expenses " + scope + " yet.";
            Txn biggest = scoped.get(0);
            for (Txn t : scoped) if (t.amount > biggest.amount) biggest = t;
            return "Your biggest expense " + scope + " was "
                    + rupees(biggest.amount) + " on "
                    + categoryName(biggest.categoryId)
                    + (biggest.notes.isEmpty() ? "" : " (" + biggest.notes + ")")
                    + " on " + dateLabel(biggest.dateMillis) + ".";
        }

        if ((q.contains("most") || q.contains("top") || q.contains("where")
                || q.contains("biggest spending") || q.contains("least")
                || q.contains("smallest")) && category == null) {
            Map<Long, Double> totals = new HashMap<>();
            double total = 0;
            for (Txn t : scoped) {
                Double current = totals.get(t.categoryId);
                totals.put(t.categoryId,
                        (current == null ? 0 : current) + t.amount);
                total += t.amount;
            }
            if (totals.isEmpty()) return "No expenses " + periodLabel + " yet.";
            long topId = 0;
            double topAmount = 0;
            for (Map.Entry<Long, Double> entry : totals.entrySet()) {
                if (entry.getValue() > topAmount) {
                    topAmount = entry.getValue();
                    topId = entry.getKey();
                }
            }
            long percent = total == 0 ? 0 : Math.round(topAmount / total * 100);
            return categoryName(topId) + " is your biggest category "
                    + periodLabel + ": " + rupees(topAmount) + " (" + percent
                    + "% of " + rupees(total) + ").";
        }

        double total = 0;
        for (Txn t : scoped) total += t.amount;
        if (scoped.isEmpty()) return "You spent nothing " + scope + ".";
        return "You spent " + rupees(total) + " " + scope + " across "
                + scoped.size() + (scoped.size() == 1 ? " expense." : " expenses.");
    }

    private long startOfDay(Calendar calendar) {
        Calendar c = (Calendar) calendar.clone();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    // --------------------------------------------------------------- settings
    private void renderSettings() {
        // Appearance
        LinearLayout appearance = cardLayout();
        appearance.addView(label("Appearance", 17, text(), true));
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        String mode = prefs.getString("theme", "system");
        Button themeButton = actionButton(
                "Theme: " + mode.substring(0, 1).toUpperCase(Locale.ENGLISH)
                        + mode.substring(1) + "  (tap to change)", false);
        LinearLayout.LayoutParams themeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        themeLp.setMargins(0, dp(12), 0, 0);
        themeButton.setLayoutParams(themeLp);
        themeButton.setOnClickListener(v -> {
            String current = prefs.getString("theme", "system");
            String next = "system".equals(current) ? "light"
                    : "light".equals(current) ? "dark" : "system";
            prefs.edit().putString("theme", next).apply();
            recreate();
        });
        appearance.addView(themeButton);
        TextView styleInfo = label(
                "UI style — tap to apply instantly.",
                13, subText(), false);
        styleInfo.setPadding(0, dp(16), 0, dp(8));
        appearance.addView(styleInfo);
        String[][] styles = {
                {"glass", "Liquid Glass", "Frosted translucent cards, soft colour glow"},
                {"classic", "Professional Classic", "Clean solid banking look"},
                {"aurora", "Aurora Neon", "Midnight with glowing teal and gold"},
        };
        for (final String[] style : styles) {
            boolean active = style[0].equals(uiStyle);
            Button styleButton = actionButton(
                    (active ? "✓ " : "") + style[1] + "\n" + style[2], active);
            styleButton.setTextSize(14);
            LinearLayout.LayoutParams styleLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
            styleLp.setMargins(0, 0, 0, dp(8));
            styleButton.setLayoutParams(styleLp);
            styleButton.setOnClickListener(v -> {
                prefs.edit().putString("ui_style", style[0])
                        .putBoolean("liquid_glass", "glass".equals(style[0]))
                        .apply();
                recreate();
            });
            appearance.addView(styleButton);
        }
        contentRoot.addView(appearance);

        // About / creator credit
        LinearLayout aboutCard = cardLayout();
        aboutCard.addView(label("ℹ️  About RooTrack", 17, text(), true));
        TextView aboutText = label("Created by Pavunraj · Free & open source",
                14, subText(), false);
        aboutText.setPadding(0, dp(4), 0, dp(8));
        aboutCard.addView(aboutText);
        Button meetButton = actionButton("Meet RooTrack", false);
        meetButton.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        meetButton.setOnClickListener(v -> showCreatorIntro(null));
        aboutCard.addView(meetButton);
        contentRoot.addView(aboutCard);

        // Expense reminders (user-set times, one or more)
        LinearLayout reminderCard = cardLayout();
        reminderCard.addView(label("⏰  Expense reminders", 17, text(), true));
        java.util.Set<String> reminderTimes =
                ReminderReceiver.reminderTimes(this);
        if (reminderTimes.isEmpty()) {
            TextView none = label("No reminders set. Add a time and "
                    + "RooTrack will remind you to add expenses.",
                    14, subText(), false);
            none.setPadding(0, dp(4), 0, dp(8));
            reminderCard.addView(none);
        } else {
            java.util.List<String> sortedTimes =
                    new ArrayList<>(reminderTimes);
            Collections.sort(sortedTimes);
            for (final String time : sortedTimes) {
                Button remove = actionButton("⏰  " + time
                        + "   (tap to remove)", false);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
                rlp.setMargins(0, dp(6), 0, 0);
                remove.setLayoutParams(rlp);
                remove.setOnClickListener(v -> {
                    java.util.Set<String> times =
                            ReminderReceiver.reminderTimes(this);
                    times.remove(time);
                    prefs.edit().putStringSet("reminder_times", times).apply();
                    ReminderReceiver.scheduleAll(this);
                    render();
                });
                reminderCard.addView(remove);
            }
        }
        Button addReminder = actionButton("➕  Add reminder time", true);
        LinearLayout.LayoutParams addRLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        addRLp.setMargins(0, dp(10), 0, 0);
        addReminder.setLayoutParams(addRLp);
        addReminder.setOnClickListener(v -> {
            if (android.os.Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(
                    android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{
                        android.Manifest.permission.POST_NOTIFICATIONS}, 42);
            }
            Calendar nowCal = Calendar.getInstance();
            new android.app.TimePickerDialog(this, (view, hour, minute) -> {
                String time = String.format(Locale.ENGLISH,
                        "%02d:%02d", hour, minute);
                java.util.Set<String> times =
                        ReminderReceiver.reminderTimes(this);
                times.add(time);
                prefs.edit().putStringSet("reminder_times", times).apply();
                ReminderReceiver.scheduleAll(this);
                Toast.makeText(this, "Reminder set for " + time,
                        Toast.LENGTH_SHORT).show();
                render();
            }, nowCal.get(Calendar.HOUR_OF_DAY),
                    nowCal.get(Calendar.MINUTE), false).show();
        });
        reminderCard.addView(addReminder);
        contentRoot.addView(reminderCard);

        // Budgets on/off (optional feature)
        LinearLayout budgetToggleCard = cardLayout();
        budgetToggleCard.addView(label("Budgets", 17, text(), true));
        TextView budgetToggleInfo = label(budgetsEnabled
                        ? "On — overall and per-category budgets below."
                        : "Off — no budget cards or alerts. "
                        + "Turn on only if you want budgets.",
                14, subText(), false);
        budgetToggleInfo.setPadding(0, dp(4), 0, dp(12));
        budgetToggleCard.addView(budgetToggleInfo);
        Button budgetToggle = actionButton(budgetsEnabled
                ? "Budgets: On  (tap to turn off)"
                : "Budgets: Off  (tap to turn on)", budgetsEnabled);
        budgetToggle.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        budgetToggle.setOnClickListener(v -> {
            budgetsEnabled = !budgetsEnabled;
            prefs.edit().putBoolean("budgets_enabled", budgetsEnabled).apply();
            render();
        });
        budgetToggleCard.addView(budgetToggle);
        contentRoot.addView(budgetToggleCard);

        // Monthly budget (overall)
        LinearLayout budgetCard = cardLayout();
        budgetCard.addView(label("Monthly budget", 17, text(), true));
        TextView budgetInfo = label(overallBudget > 0
                        ? "Overall budget: " + rupees(overallBudget) + " / month"
                        : "Overall budget: not set (using the sum of "
                        + "category budgets below)",
                15, subText(), false);
        budgetInfo.setPadding(0, dp(4), 0, dp(12));
        budgetCard.addView(budgetInfo);
        Button overallButton = actionButton(overallBudget > 0
                ? "✏️  Edit overall budget" : "➕  Add overall budget", true);
        overallButton.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        overallButton.setOnClickListener(v -> showOverallBudgetDialog());
        budgetCard.addView(overallButton);
        if (budgetsEnabled) contentRoot.addView(budgetCard);

        // Categories & budgets
        LinearLayout catsCard = cardLayout();
        catsCard.addView(label("Category budgets", 17, text(), true));
        TextView catsHint = label(
                "Tap Edit next to a category to add or change its budget.",
                13, subText(), false);
        catsHint.setPadding(0, dp(2), 0, dp(6));
        catsCard.addView(catsHint);
        for (final Category cat : categories) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            texts.addView(label(cat.emoji + "  " + cat.name, 16, text(), false));
            texts.addView(label(cat.budget > 0
                    ? rupees(cat.budget) + " / month"
                    : "No budget set", 13, subText(), false));
            row.addView(texts);
            Button edit = actionButton(cat.budget > 0 ? "Edit" : "Add budget", false);
            edit.setOnClickListener(v -> showBudgetDialog(cat));
            row.addView(edit);
            row.setOnClickListener(v -> showBudgetDialog(cat));
            catsCard.addView(row);
        }
        Button addCategory = actionButton("+  Add category", false);
        LinearLayout.LayoutParams addCatLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        addCatLp.setMargins(0, dp(10), 0, 0);
        addCategory.setLayoutParams(addCatLp);
        addCategory.setOnClickListener(v -> showAddCategoryDialog());
        catsCard.addView(addCategory);
        if (budgetsEnabled) contentRoot.addView(catsCard);

        // Backup
        LinearLayout backup = cardLayout();
        backup.addView(label("Backup (CSV)", 17, text(), true));
        TextView backupHint = label(
                "Export saves a CSV file in your phone's "
                        + "Download/ExpenseTracker folder. Import reads a CSV "
                        + "back in (date,amount,category,notes).",
                14, subText(), false);
        backupHint.setPadding(0, dp(4), 0, dp(12));
        backup.addView(backupHint);

        Button export = actionButton("⬇  Export to Downloads", true);
        export.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        export.setOnClickListener(v -> exportCsvToDownloads());
        backup.addView(export);

        Button importButton = actionButton("⬆  Import from CSV", false);
        LinearLayout.LayoutParams importLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        importLp.setMargins(0, dp(10), 0, 0);
        importButton.setLayoutParams(importLp);
        importButton.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQUEST_IMPORT_CSV);
        });
        backup.addView(importButton);
        contentRoot.addView(backup);

        // Storage: internal vs Obsidian-style vault folder
        LinearLayout storage = cardLayout();
        storage.addView(label("Storage", 17, text(), true));
        TextView info = label(vaultUri != null
                        ? "📁 Vault folder: " + vaultName + "\n"
                        + "Your data lives as plain files in that folder "
                        + "(expense_tracker_data.json + expenses.csv), like "
                        + "an Obsidian vault. You can see, copy, back up or "
                        + "sync that folder yourself. The app reads and "
                        + "writes those files directly."
                        : "Currently using the app's private storage on this "
                        + "phone.\n\nOr switch to a vault folder (like "
                        + "Obsidian): pick any folder on your phone and your "
                        + "data will live there as plain files "
                        + "(expense_tracker_data.json + expenses.csv) that "
                        + "you control.",
                14, subText(), false);
        info.setPadding(0, dp(4), 0, dp(12));
        storage.addView(info);

        Button chooseVault = actionButton(vaultUri != null
                ? "📁  Change vault folder" : "📁  Choose vault folder", true);
        chooseVault.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        chooseVault.setOnClickListener(v -> {
            restoreMode = false;
            pickVaultFolder();
        });
        storage.addView(chooseVault);
        Button restoreVault = actionButton(
                "♻️  Restore from existing folder", false);
        LinearLayout.LayoutParams restoreLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        restoreLp.setMargins(0, dp(10), 0, 0);
        restoreVault.setLayoutParams(restoreLp);
        restoreVault.setOnClickListener(v -> {
            restoreMode = true;
            pickVaultFolder();
        });
        storage.addView(restoreVault);

        contentRoot.addView(storage);
    }

    private void confirmUseInternalStorage() {
        new AlertDialog.Builder(this)
                .setTitle("Switch to app private storage?")
                .setMessage("Your current expenses will be copied into the "
                        + "app's private storage. The files in your vault "
                        + "folder stay untouched.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Switch", (dialog, which) -> {
                    vaultUri = null;
                    vaultName = "";
                    getSharedPreferences("settings", MODE_PRIVATE).edit()
                            .remove("vault_uri").remove("vault_name").apply();
                    persist();
                    Toast.makeText(this, "Now using app private storage",
                            Toast.LENGTH_SHORT).show();
                    reload();
                })
                .show();
    }

    private void showOverallBudgetDialog() {
        final EditText input = new EditText(this);
        styleInput(input);
        input.setHint("Overall monthly budget in ₹ (0 = use category budgets)");
        input.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (overallBudget > 0) {
            input.setText(overallBudget == Math.floor(overallBudget)
                    ? String.valueOf((long) overallBudget)
                    : String.valueOf(overallBudget));
        }
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("Overall monthly budget")
                .setView(wrapper)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    double budget = parseAmount(input.getText().toString());
                    overallBudget = Math.max(0, budget);
                    persist();
                    Toast.makeText(this, overallBudget > 0
                                    ? "Budget set to " + rupees(overallBudget)
                                    : "Overall budget cleared",
                            Toast.LENGTH_SHORT).show();
                    reload();
                })
                .show();
    }

    /** Parses a user-typed amount, tolerating ₹ and commas. 0 if invalid. */
    /**
     * Evaluates an amount expression like "12+78+12" so several small
     * expenses can be entered in one entry. Returns 0 if invalid.
     */
    private double parseAmountExpression(String raw) {
        if (raw == null) return 0;
        String expr = raw.replace("₹", "").replace(",", "")
                .replace("×", "*").replace("÷", "/").trim();
        if (expr.isEmpty()) return 0;
        try {
            int[] pos = {0};
            double value = parseExpressionSum(expr, pos);
            skipSpaces(expr, pos);
            if (pos[0] != expr.length()) return 0;
            if (Double.isNaN(value) || Double.isInfinite(value)) return 0;
            return value;
        } catch (Exception e) {
            return 0;
        }
    }

    private void skipSpaces(String expr, int[] pos) {
        while (pos[0] < expr.length() && expr.charAt(pos[0]) == ' ') pos[0]++;
    }

    private double parseExpressionSum(String expr, int[] pos) {
        double value = parseExpressionProduct(expr, pos);
        while (true) {
            skipSpaces(expr, pos);
            if (pos[0] < expr.length() && expr.charAt(pos[0]) == '+') {
                pos[0]++;
                value += parseExpressionProduct(expr, pos);
            } else if (pos[0] < expr.length() && expr.charAt(pos[0]) == '-') {
                pos[0]++;
                value -= parseExpressionProduct(expr, pos);
            } else {
                return value;
            }
        }
    }

    private double parseExpressionProduct(String expr, int[] pos) {
        double value = parseExpressionAtom(expr, pos);
        while (true) {
            skipSpaces(expr, pos);
            if (pos[0] < expr.length() && expr.charAt(pos[0]) == '*') {
                pos[0]++;
                value *= parseExpressionAtom(expr, pos);
            } else if (pos[0] < expr.length() && expr.charAt(pos[0]) == '/') {
                pos[0]++;
                double divisor = parseExpressionAtom(expr, pos);
                if (divisor == 0) throw new ArithmeticException("divide by zero");
                value /= divisor;
            } else {
                return value;
            }
        }
    }

    private double parseExpressionAtom(String expr, int[] pos) {
        skipSpaces(expr, pos);
        if (pos[0] < expr.length() && expr.charAt(pos[0]) == '(') {
            pos[0]++;
            double value = parseExpressionSum(expr, pos);
            skipSpaces(expr, pos);
            if (pos[0] >= expr.length() || expr.charAt(pos[0]) != ')') {
                throw new IllegalArgumentException("missing )");
            }
            pos[0]++;
            return value;
        }
        if (pos[0] < expr.length() && expr.charAt(pos[0]) == '-') {
            pos[0]++;
            return -parseExpressionAtom(expr, pos);
        }
        if (pos[0] < expr.length() && expr.charAt(pos[0]) == '+') {
            pos[0]++;
            return parseExpressionAtom(expr, pos);
        }
        int start = pos[0];
        boolean dotSeen = false;
        while (pos[0] < expr.length()) {
            char ch = expr.charAt(pos[0]);
            if (Character.isDigit(ch)) {
                pos[0]++;
            } else if (ch == '.' && !dotSeen) {
                dotSeen = true;
                pos[0]++;
            } else {
                break;
            }
        }
        if (start == pos[0]) throw new IllegalArgumentException("number expected");
        return Double.parseDouble(expr.substring(start, pos[0]));
    }

    private double parseAmount(String raw) {
        try {
            double value = Double.parseDouble(
                    raw.replace("₹", "").replace(",", "").trim());
            if (Double.isNaN(value) || Double.isInfinite(value)) return 0;
            return value;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void showBudgetDialog(final Category cat) {
        final EditText input = new EditText(this);
        input.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        styleInput(input);
        input.setHint("Monthly budget in ₹ (0 = no budget)");
        input.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (cat.budget > 0) {
            input.setText(cat.budget == Math.floor(cat.budget)
                    ? String.valueOf((long) cat.budget)
                    : String.valueOf(cat.budget));
        }
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(input);
        new AlertDialog.Builder(this)
                .setTitle(cat.emoji + " " + cat.name)
                .setView(wrapper)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    cat.budget = Math.max(0,
                            parseAmount(input.getText().toString()));
                    persist();
                    Toast.makeText(this, cat.budget > 0
                                    ? cat.name + " budget: " + rupees(cat.budget)
                                    : cat.name + " budget cleared",
                            Toast.LENGTH_SHORT).show();
                    reload();
                })
                .show();
    }

    private void showAddCategoryDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText nameInput = new EditText(this);
        nameInput.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        styleInput(nameInput);
        nameInput.setHint("Category name");
        form.addView(nameInput);
        final EditText budgetInput = new EditText(this);
        budgetInput.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        styleInput(budgetInput);
        budgetInput.setHint("Monthly budget in ₹ (optional)");
        budgetInput.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        form.addView(budgetInput);
        new AlertDialog.Builder(this)
                .setTitle("Add Category")
                .setView(form)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Add", (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "Give the category a name",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    for (Category existingCat : categories) {
                        if (existingCat.name.equalsIgnoreCase(name)) {
                            Toast.makeText(this,
                                    "A category with that name already exists",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    Category created = new Category();
                    created.id = nextId(true);
                    created.name = name;
                    created.emoji = "🏷️";
                    created.color = 0xFF5E35B1;
                    created.budget = Math.max(0,
                            parseAmount(budgetInput.getText().toString()));
                    categories.add(created);
                    persist();
                    Toast.makeText(this, "Category added",
                            Toast.LENGTH_SHORT).show();
                    reload();
                })
                .show();
    }

    // -------------------------------------------------------------------- CSV
    private String csvEscape(String field) {
        // Stop Excel reading notes like "12 + 78" as formulas.
        if (!field.isEmpty() && "=+-@".indexOf(field.charAt(0)) >= 0) {
            field = "'" + field;
        }
        if (field.contains(",") || field.contains("\"") || field.contains("\n")) {
            return "\"" + field.replace("\"", "\"\"") + "\"";
        }
        return field;
    }

    private void exportCsvToDownloads() {
        String csv = buildCsv();
        String fileName = "expenses_"
                + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.ENGLISH)
                        .format(new java.util.Date())
                + ".csv";
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            values.put(MediaStore.Downloads.MIME_TYPE, "text/csv");
            values.put(MediaStore.Downloads.RELATIVE_PATH,
                    "Download/ExpenseTracker");
            values.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IllegalStateException("No URI");
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IllegalStateException("No stream");
                out.write(csv.getBytes(StandardCharsets.UTF_8));
            }
            values.clear();
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            getContentResolver().update(uri, values, null, null);
            Toast.makeText(this,
                    "Saved to Download/ExpenseTracker/" + fileName,
                    Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Export failed: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private String vaultDisplayName(Uri treeUri) {
        try {
            String treeId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeId);
            Cursor cursor = getContentResolver().query(docUri,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null);
            if (cursor != null) {
                String name = null;
                if (cursor.moveToFirst()) name = cursor.getString(0);
                cursor.close();
                if (name != null && !name.isEmpty()) return name;
            }
        } catch (Exception ignored) {
            // Fall through to the path-based name.
        }
        String segment = treeUri.getLastPathSegment();
        return segment == null ? "chosen folder" : segment;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            if (requestCode == REQUEST_PICK_VAULT) maybeShowStorageSetup();
            return;
        }
        if (requestCode == REQUEST_PICK_VAULT) {
            Uri picked = data.getData();
            if (restoreMode && !vaultFileExistsIn(picked, VAULT_JSON)
                    && !vaultFileExistsIn(picked, VAULT_BACKUP)) {
                restoreMode = false;
                Toast.makeText(this,
                        "No RooTrack data in that folder. "
                                + "Pick your old RooTrack folder.",
                        Toast.LENGTH_LONG).show();
                maybeShowStorageSetup();
                return;
            }
            boolean wasRestore = restoreMode;
            restoreMode = false;
            try {
                int flags = data.getFlags()
                        & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                getContentResolver().takePersistableUriPermission(picked, flags);
            } catch (Exception ignored) {
                // Some pickers grant access without persistable permission;
                // the vault still works for this session.
            }
            // Snapshot current data into the internal DB first, so
            // switching folders can never lose the current vault's data.
            persistToInternal();
            vaultUri = picked;
            vaultName = vaultDisplayName(picked);
            getSharedPreferences("settings", MODE_PRIVATE).edit()
                    .putString("vault_uri", picked.toString())
                    .putString("vault_name", vaultName)
                    .putBoolean("storage_setup_done", true)
                    .apply();
            // If the folder already has tracker data, reload() loads it.
            // Otherwise reload() writes the current data into the folder.
            Toast.makeText(this, wasRestore
                            ? "Data restored from: " + vaultName
                            : "Vault folder set: " + vaultName,
                    Toast.LENGTH_LONG).show();
            reload();
            return;
        }
        if (requestCode != REQUEST_IMPORT_CSV) {
            return;
        }
        try (InputStream in = getContentResolver().openInputStream(data.getData());
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder content = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line).append('\n');
            }
            importCsv(content.toString());
        } catch (Exception e) {
            Toast.makeText(this, "Import failed: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private List<List<String>> parseCsv(String content) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < content.length(); i++) {
            char ch = content.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < content.length() && content.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(ch);
                }
            } else if (ch == '"') {
                inQuotes = true;
            } else if (ch == ',') {
                row.add(field.toString());
                field.setLength(0);
            } else if (ch == '\n') {
                row.add(field.toString());
                field.setLength(0);
                if (row.size() > 1 || !row.get(0).trim().isEmpty()) rows.add(row);
                row = new ArrayList<>();
            } else if (ch != '\r') {
                field.append(ch);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        return rows;
    }

    private long findOrCreateCategory(String name) {
        String effective = name.isEmpty() ? "Special/One-Time" : name;
        for (Category cat : categories) {
            if (cat.name.equalsIgnoreCase(effective)) return cat.id;
        }
        Category created = new Category();
        created.id = nextId(true);
        created.name = effective;
        created.emoji = "🏷️";
        created.color = 0xFF5E35B1;
        created.budget = 0;
        categories.add(created);
        return created.id;
    }

    private void importCsv(String content) {
        List<List<String>> rows = parseCsv(content);
        if (rows.isEmpty()) {
            Toast.makeText(this, "That file is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        int start = 0;
        List<String> header = rows.get(0);
        if (header.size() >= 2
                && header.get(0).trim().equalsIgnoreCase("date")
                && header.get(1).trim().equalsIgnoreCase("amount")) {
            start = 1;
        }
        SimpleDateFormat[] formats = {
                new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH),
                new SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH),
                new SimpleDateFormat("dd-MM-yyyy", Locale.ENGLISH),
        };
        for (SimpleDateFormat format : formats) format.setLenient(false);
        int imported = 0;
        int skipped = 0;
        {
            for (int i = start; i < rows.size(); i++) {
                List<String> row = rows.get(i);
                if (row.size() < 3) {
                    skipped++;
                    continue;
                }
                java.util.Date date = null;
                for (SimpleDateFormat format : formats) {
                    try {
                        date = format.parse(row.get(0).trim());
                        break;
                    } catch (Exception ignored) {
                        // Try the next format.
                    }
                }
                double amount = parseAmount(row.get(1));
                if (date == null || amount <= 0
                        || isFutureDay(date.getTime())) {
                    skipped++;
                    continue;
                }
                long catId = findOrCreateCategory(row.get(2).trim());
                String note = row.size() > 3 ? row.get(3).trim() : "";
                boolean duplicate = false;
                for (Txn existing : transactions) {
                    if (existing.categoryId == catId
                            && Math.abs(existing.amount - amount) < 0.005
                            && dayKey(existing.dateMillis)
                                    .equals(dayKey(date.getTime()))
                            && existing.notes.equals(note)) {
                        duplicate = true;
                        break;
                    }
                }
                if (duplicate) {
                    skipped++;
                    continue;
                }
                Txn txn = new Txn();
                txn.id = nextId(false);
                txn.dateMillis = date.getTime();
                txn.amount = amount;
                txn.categoryId = catId;
                txn.notes = note;
                transactions.add(txn);
                imported++;
            }
        }
        if (imported > 0) persist();
        Toast.makeText(this, "Imported " + imported + " expenses"
                        + (skipped > 0 ? ", skipped " + skipped + " bad rows" : ""),
                Toast.LENGTH_LONG).show();
        reload();
    }
}
