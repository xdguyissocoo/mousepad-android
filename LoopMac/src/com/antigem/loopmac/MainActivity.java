package com.antigem.loopmac;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MainActivity extends Activity {
    static final String STATUS = "com.antigem.loopmac.STATUS";
    private static final int REQ_PICK = 11;
    private static final int REQ_PICK_START = 12;
    private static final int REQ_PICK_END = 13;
    private static final int REQ_PICK_LONG = 14;
    private static final int REQ_PICK_SEND = 15;
    private static final int REQ_PERMS = 22;
    private static final int REQ_IMPORT = 30;
    private static final int REQ_EXPORT = 31;

    private static final int BG = 0xFFF6F7FB;
    private static final int SURFACE = 0xFFFFFFFF;
    private static final int PRIMARY = 0xFF635BFF;
    private static final int PRIMARY_DARK = 0xFF4F46E5;
    private static final int PURPLE = 0xFF8B5CF6;
    private static final int TEAL = 0xFF0EA5A4;
    private static final int TEXT = 0xFF1B1B1F;
    private static final int MUTED = 0xFF6B7280;
    private static final int BORDER = 0xFFE8EAF0;
    private static final int GREEN = 0xFF16A34A;
    private static final int AMBER = 0xFFF59E0B;
    private static final int RED = 0xFFEF4444;

    private static final String[] SPEED_LABELS = {"0.5×", "1×", "2×", "4×"};

    private ArrayList<Step> steps = new ArrayList<Step>();
    private ArrayList<Macro> macros = new ArrayList<Macro>();
    private ArrayList<String> macroNames = new ArrayList<String>();
    private ArrayAdapter<String> macroAdapter;
    private Spinner macroSpinner;
    private Step pendingSwipe;
    private Step pendingMessage;

    private LinearLayout stepBox;
    private TextView statusText;
    private TextView progressText;
    private ProgressBar progressBar;
    private View statusDot;
    private Chip accessChip;
    private Chip overlayChip;
    private Chip cameraChip;
    private TextView stepCountText;
    private EditText loopField;
    private EditText delayField;
    private EditText jitterField;
    private Spinner speedSpinner;
    private Switch floatingSwitch;
    private Button startButton;

    private String lastLog = "Ready to build a loop";

    private final BroadcastReceiver statusReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String text = intent.getStringExtra("text");
            if (text != null) {
                lastLog = text;
                if (text.startsWith("Stopped") || text.startsWith("Finished")) resetStartButton();
            }
            updateText();
        }
    };

    private final BroadcastReceiver progressReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent.getBooleanExtra("reset", false)) {
                progressBar.setProgress(0);
                progressText.setText("Idle · press START LOOP to begin");
                return;
            }
            int round = intent.getIntExtra("round", 0);
            int repeats = intent.getIntExtra("repeats", 0);
            int step = intent.getIntExtra("step", 0);
            int count = intent.getIntExtra("stepCount", 0);
            long eta = intent.getLongExtra("etaMs", -1);
            boolean paused = intent.getBooleanExtra("paused", false);

            progressBar.setMax(Math.max(1, count));
            progressBar.setProgress(Math.min(step, Math.max(1, count)));
            String etaText = eta < 0 ? "∞" : formatTime(eta);
            progressText.setText("Round " + round + (repeats > 0 ? "/" + repeats : "/∞")
                    + " · step " + step + "/" + count
                    + (paused ? " · PAUSED" : " · ~" + etaText + " left"));
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        steps = Store.loadSteps(this);
        macros = Store.loadMacros(this);

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(BG);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(16));

        content.addView(buildHeader());
        content.addView(buildSetupCard());
        content.addView(buildPresetsCard());
        content.addView(buildSequenceCard());
        content.addView(buildAddCard());
        content.addView(buildSettingsCard());

        TextView note = new TextView(this);
        note.setText("Tip: tap a point while your target app is open, then come back and add more steps. "
                + "Use the floating controls to pause without leaving your app.");
        note.setTextSize(11);
        note.setTextColor(MUTED);
        note.setPadding(dp(4), dp(4), dp(4), dp(6));
        content.addView(note);

        scroll.addView(content, new ScrollView.LayoutParams(MATCH, WRAP));
        scroll.setLayoutParams(new LinearLayout.LayoutParams(MATCH, 0, 1f));
        screen.addView(scroll);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setBackgroundColor(SURFACE);
        bottom.setPadding(dp(16), dp(12), dp(16), dp(12));
        View divider = new View(this);
        divider.setBackgroundColor(BORDER);
        screen.addView(divider, new LinearLayout.LayoutParams(MATCH, 1));

        Button clearButton = button("Clear", MUTED, SURFACE, BORDER, new View.OnClickListener() {
            public void onClick(View v) {
                steps.clear();
                saveAndRefresh();
            }
        });
        startButton = button("START LOOP", Color.WHITE, PRIMARY, PRIMARY, new View.OnClickListener() {
            public void onClick(View v) {
                toggleLoop();
            }
        });
        startButton.setTypeface(null, Typeface.BOLD);
        startButton.setTextSize(15);
        bottom.addView(clearButton, new LinearLayout.LayoutParams(dp(88), dp(48)));
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(0, dp(48), 1f);
        startParams.setMargins(dp(10), 0, 0, 0);
        bottom.addView(startButton, startParams);
        screen.addView(bottom);

        setContentView(screen);

        refreshMacroSpinner(null);
        askPermissions();
        refreshSteps();
        updateText();
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerReceiver(statusReceiver, new IntentFilter(STATUS));
        registerReceiver(progressReceiver, new IntentFilter(MacroService.PROGRESS));
    }

    @Override
    protected void onStop() {
        try {
            unregisterReceiver(statusReceiver);
            unregisterReceiver(progressReceiver);
        } catch (Exception ignored) {
        }
        super.onStop();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null) return;

        if (request == REQ_PICK) {
            addTap(data);
        } else if (request == REQ_PICK_START) {
            pendingSwipe = new Step();
            pendingSwipe.type = Step.SWIPE;
            pendingSwipe.x = data.getIntExtra("x", 0);
            pendingSwipe.y = data.getIntExtra("y", 0);
            Toast.makeText(this, "Now tap the end point", Toast.LENGTH_SHORT).show();
            startActivityForResult(new Intent(this, PickPointActivity.class), REQ_PICK_END);
        } else if (request == REQ_PICK_END && pendingSwipe != null) {
            pendingSwipe.x2 = data.getIntExtra("x", 0);
            pendingSwipe.y2 = data.getIntExtra("y", 0);
            durationDialog("Swipe duration", pendingSwipe, 400);
            pendingSwipe = null;
        } else if (request == REQ_PICK_LONG) {
            Step s = new Step();
            s.type = Step.LONG_PRESS;
            s.x = data.getIntExtra("x", 0);
            s.y = data.getIntExtra("y", 0);
            durationDialog("Long press duration", s, 800);
        } else if (request == REQ_PICK_SEND && pendingMessage != null) {
            pendingMessage.useSendPoint = true;
            pendingMessage.sendX = data.getIntExtra("x", 0);
            pendingMessage.sendY = data.getIntExtra("y", 0);
            confirmMessage(pendingMessage);
            pendingMessage = null;
        } else if (request == REQ_EXPORT) {
            writeExport(data.getData());
        } else if (request == REQ_IMPORT) {
            readImport(data.getData());
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        updateText();
    }

    // ---------- UI construction ----------

    private LinearLayout buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(20), dp(18), dp(20), dp(18));
        GradientDrawable gradient = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{PRIMARY_DARK, PRIMARY, PURPLE});
        gradient.setCornerRadius(dp(22));
        header.setBackground(gradient);
        header.setElevation(dp(3));

        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("LoopMac");
        title.setTextSize(24);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.WHITE);
        top.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1f));

        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(10), dp(6), dp(10), dp(6));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(0x33FFFFFF);
        pillBg.setCornerRadius(dp(30));
        pill.setBackground(pillBg);
        statusDot = new View(this);
        statusDot.setLayoutParams(new LinearLayout.LayoutParams(dp(8), dp(8)));
        pill.addView(statusDot);
        TextView pillText = new TextView(this);
        pillText.setText("LIVE");
        pillText.setTextSize(10);
        pillText.setTypeface(null, Typeface.BOLD);
        pillText.setTextColor(Color.WHITE);
        pillText.setPadding(dp(6), 0, 0, 0);
        pill.addView(pillText);
        top.addView(pill);
        header.addView(top);

        statusText = new TextView(this);
        statusText.setTextSize(12);
        statusText.setTextColor(0xEEFFFFFF);
        statusText.setPadding(0, dp(6), 0, dp(2));
        header.addView(statusText);

        progressText = new TextView(this);
        progressText.setTextSize(11);
        progressText.setTextColor(0xCCFFFFFF);
        header.addView(progressText);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(1);
        progressBar.setProgress(0);
        progressBar.setProgressTintList(ColorStateList.valueOf(Color.WHITE));
        progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(0x55FFFFFF));
        progressBar.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(6)));
        ((LinearLayout.LayoutParams) progressBar.getLayoutParams()).topMargin = dp(8);
        header.addView(progressBar);
        return header;
    }

    private LinearLayout buildSetupCard() {
        LinearLayout setup = card("Setup", "Enable these once to unlock all actions");
        accessChip = new Chip(this, "Accessibility");
        accessChip.view.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        overlayChip = new Chip(this, "Overlay");
        overlayChip.view.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(MainActivity.this)) {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } else {
                    Toast.makeText(MainActivity.this, "Overlay is already enabled", Toast.LENGTH_SHORT).show();
                }
            }
        });
        cameraChip = new Chip(this, "Camera");
        cameraChip.view.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                askPermissions();
            }
        });
        LinearLayout chips = row();
        chips.addView(accessChip.view, lp(1));
        chips.addView(overlayChip.view, lp(1));
        chips.addView(cameraChip.view, lp(1));
        setup.addView(chips, new LinearLayout.LayoutParams(MATCH, WRAP));
        return setup;
    }

    private LinearLayout buildPresetsCard() {
        LinearLayout presets = card("Saved macros", "Store and share complete setups");
        macroSpinner = new Spinner(this);
        macroAdapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_dropdown_item, macroNames);
        macroSpinner.setAdapter(macroAdapter);
        presets.addView(macroSpinner, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout actions = row();
        actions.setPadding(0, dp(6), 0, 0);
        actions.addView(smallOutline("Save", new View.OnClickListener() {
            public void onClick(View v) { saveMacro(); }
        }), lp(1));
        actions.addView(smallOutline("Load", new View.OnClickListener() {
            public void onClick(View v) { loadMacro(); }
        }), lp(1));
        actions.addView(smallOutline("Rename", new View.OnClickListener() {
            public void onClick(View v) { renameMacro(); }
        }), lp(1));
        actions.addView(smallOutline("Delete", new View.OnClickListener() {
            public void onClick(View v) { deleteMacro(); }
        }), lp(1));
        presets.addView(actions, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout transfer = row();
        transfer.setPadding(0, dp(6), 0, 0);
        transfer.addView(smallOutline("Import JSON", new View.OnClickListener() {
            public void onClick(View v) { importMacro(); }
        }), lp(1));
        transfer.addView(smallOutline("Export JSON", new View.OnClickListener() {
            public void onClick(View v) { exportMacro(); }
        }), lp(1));
        presets.addView(transfer, new LinearLayout.LayoutParams(MATCH, WRAP));
        return presets;
    }

    private LinearLayout buildSequenceCard() {
        LinearLayout sequence = card("Sequence", "Actions run in this order");
        stepCountText = new TextView(this);
        stepCountText.setTextSize(12);
        stepCountText.setTextColor(PRIMARY);
        LinearLayout seqHeader = row();
        seqHeader.addView(new TextView(this), lp(1));
        seqHeader.addView(stepCountText);
        sequence.addView(seqHeader);
        stepBox = new LinearLayout(this);
        stepBox.setOrientation(LinearLayout.VERTICAL);
        stepBox.setBackgroundColor(0xFFFAFAFD);
        stepBox.setPadding(dp(10), dp(10), dp(10), dp(10));
        setRounded(stepBox, SURFACE, BORDER, dp(14));
        sequence.addView(stepBox, new LinearLayout.LayoutParams(MATCH, WRAP));
        return sequence;
    }

    private LinearLayout buildAddCard() {
        LinearLayout add = card("Add an action", "Tap a tile to append a step");
        add.addView(tileRow(tile("◎", "Tap point", new View.OnClickListener() {
            public void onClick(View v) {
                startActivityForResult(new Intent(MainActivity.this, PickPointActivity.class), REQ_PICK);
            }
        }), tile("☀", "Flashlight", new View.OnClickListener() {
            public void onClick(View v) { addFlashDialog(); }
        })));
        add.addView(tileRow(tile("↗", "Open app", new View.OnClickListener() {
            public void onClick(View v) { addAppDialog(); }
        }), tile("◷", "Wait", new View.OnClickListener() {
            public void onClick(View v) { addWaitDialog(); }
        })));
        add.addView(tileRow(tile("⇢", "Swipe", new View.OnClickListener() {
            public void onClick(View v) {
                startActivityForResult(new Intent(MainActivity.this, PickPointActivity.class), REQ_PICK_START);
            }
        }), tile("◉", "Long press", new View.OnClickListener() {
            public void onClick(View v) {
                startActivityForResult(new Intent(MainActivity.this, PickPointActivity.class), REQ_PICK_LONG);
            }
        })));
        add.addView(tileRow(tile("T", "Type text", new View.OnClickListener() {
            public void onClick(View v) { addTextDialog(); }
        }), tile("✉", "Message burst", new View.OnClickListener() {
            public void onClick(View v) { addMessageDialog(); }
        })));
        return add;
    }

    private LinearLayout buildSettingsCard() {
        LinearLayout settings = card("Loop settings", "Fine-tune how the sequence repeats");
        loopField = field("0 = forever", InputType.TYPE_CLASS_NUMBER);
        loopField.setText(String.valueOf(Store.getInt(this, "loops", 0)));
        settings.addView(labeledRow("Times to repeat", loopField, "rounds"));
        delayField = field("500", InputType.TYPE_CLASS_NUMBER);
        delayField.setText(String.valueOf(Store.getInt(this, "delay", 500)));
        settings.addView(labeledRow("Pause between steps", delayField, "ms"));
        jitterField = field("0", InputType.TYPE_CLASS_NUMBER);
        jitterField.setText(String.valueOf(Store.getInt(this, "jitter", 0)));
        settings.addView(labeledRow("Random timing jitter", jitterField, "±ms"));

        LinearLayout speedRow = row();
        TextView speedLabel = new TextView(this);
        speedLabel.setText("Speed");
        speedLabel.setTextSize(13);
        speedLabel.setTextColor(TEXT);
        speedLabel.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP, 1f));
        speedRow.addView(speedLabel);
        speedSpinner = new Spinner(this);
        speedSpinner.setAdapter(new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_dropdown_item, SPEED_LABELS));
        int savedSpeed = Store.getInt(this, "speed", 1);
        speedSpinner.setSelection(savedSpeed >= 0 && savedSpeed < SPEED_LABELS.length ? savedSpeed : 1);
        speedRow.addView(speedSpinner);
        settings.addView(speedRow);

        floatingSwitch = new Switch(this);
        floatingSwitch.setText("Floating play / pause / stop controls");
        floatingSwitch.setTextSize(13);
        floatingSwitch.setTextColor(TEXT);
        floatingSwitch.setChecked(Store.getBool(this, "floating", true));
        floatingSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Store.putBool(MainActivity.this, "floating", checked);
                if (checked || MacroService.isActive()) {
                    Intent svc = new Intent(MainActivity.this, MacroService.class);
                    svc.setAction(checked ? MacroService.ACTION_SHOW_OVERLAY : MacroService.ACTION_HIDE_OVERLAY);
                    startServiceCompat(svc);
                }
            }
        });
        settings.addView(floatingSwitch);
        return settings;
    }

    // ---------- Macros ----------

    private void refreshMacroSpinner(String selectedName) {
        macroNames.clear();
        macroNames.add("+ New macro");
        for (Macro m : macros) macroNames.add(m.name);
        macroAdapter.notifyDataSetChanged();
        int index = 0;
        if (selectedName != null) {
            for (int i = 0; i < macros.size(); i++) {
                if (macros.get(i).name.equals(selectedName)) index = i + 1;
            }
        }
        macroSpinner.setSelection(index);
    }

    private String selectedMacroName() {
        int pos = macroSpinner.getSelectedItemPosition();
        if (pos <= 0 || pos > macros.size()) return null;
        return macros.get(pos - 1).name;
    }

    private Macro macroFromUi(String name) {
        Macro m = new Macro();
        m.name = name;
        m.steps = new ArrayList<Step>(steps);
        m.loops = parseInt(loopField.getText().toString(), 0);
        m.delay = Math.max(0, parseInt(delayField.getText().toString(), 500));
        m.jitter = Math.max(0, parseInt(jitterField.getText().toString(), 0));
        m.speed = speedSpinner.getSelectedItemPosition();
        return m;
    }

    private void saveSettings() {
        Store.putInt(this, "loops", parseInt(loopField.getText().toString(), 0));
        Store.putInt(this, "delay", Math.max(0, parseInt(delayField.getText().toString(), 500)));
        Store.putInt(this, "jitter", Math.max(0, parseInt(jitterField.getText().toString(), 0)));
        Store.putInt(this, "speed", speedSpinner.getSelectedItemPosition());
    }

    private void saveMacro() {
        String existing = selectedMacroName();
        String initial = existing == null ? "Macro " + (macros.size() + 1) : existing;
        promptName("Save macro", initial, new NameCallback() {
            public void onName(String name) {
                if (name.isEmpty()) return;
                Macro fresh = macroFromUi(name);
                boolean replaced = false;
                for (int i = 0; i < macros.size(); i++) {
                    if (macros.get(i).name.equals(name)) {
                        macros.set(i, fresh);
                        replaced = true;
                        break;
                    }
                }
                if (!replaced) macros.add(fresh);
                Store.saveMacros(MainActivity.this, macros);
                refreshMacroSpinner(name);
                Toast.makeText(MainActivity.this, replaced ? "Macro updated" : "Macro saved",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void loadMacro() {
        String name = selectedMacroName();
        if (name == null) {
            Toast.makeText(this, "Select a saved macro first", Toast.LENGTH_SHORT).show();
            return;
        }
        for (Macro m : macros) {
            if (m.name.equals(name)) {
                applyMacro(m);
                Toast.makeText(this, "Loaded " + m.name, Toast.LENGTH_SHORT).show();
                return;
            }
        }
    }

    private void applyMacro(Macro m) {
        steps = new ArrayList<Step>(m.steps);
        loopField.setText(String.valueOf(m.loops));
        delayField.setText(String.valueOf(m.delay));
        jitterField.setText(String.valueOf(m.jitter));
        speedSpinner.setSelection(m.speed >= 0 && m.speed < SPEED_LABELS.length ? m.speed : 1);
        saveSettings();
        saveAndRefresh();
    }

    private void renameMacro() {
        final String old = selectedMacroName();
        if (old == null) {
            Toast.makeText(this, "Select a saved macro first", Toast.LENGTH_SHORT).show();
            return;
        }
        promptName("Rename macro", old, new NameCallback() {
            public void onName(String name) {
                if (name.isEmpty()) return;
                for (Macro m : macros) {
                    if (m != null && !m.name.equals(old) && m.name.equals(name)) {
                        Toast.makeText(MainActivity.this, "That name is already used", Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                for (Macro m : macros) {
                    if (m.name.equals(old)) {
                        m.name = name;
                        break;
                    }
                }
                Store.saveMacros(MainActivity.this, macros);
                refreshMacroSpinner(name);
            }
        });
    }

    private void deleteMacro() {
        final String name = selectedMacroName();
        if (name == null) {
            Toast.makeText(this, "Select a saved macro first", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Delete " + name + "?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        for (int i = 0; i < macros.size(); i++) {
                            if (macros.get(i).name.equals(name)) {
                                macros.remove(i);
                                break;
                            }
                        }
                        Store.saveMacros(MainActivity.this, macros);
                        refreshMacroSpinner(null);
                        Toast.makeText(MainActivity.this, "Macro deleted", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void exportMacro() {
        String name = selectedMacroName();
        if (name == null) name = "LoopMac-macro";
        try {
            final String json = macroFromUi(name).toJson().toString();
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, name.replace(' ', '_') + ".json");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(intent, REQ_EXPORT);
        } catch (Exception e) {
            Toast.makeText(this, "Export failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void importMacro() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(intent, REQ_IMPORT);
    }

    private void writeExport(Uri uri) {
        if (uri == null) return;
        try {
            OutputStream out = getContentResolver().openOutputStream(uri);
            if (out == null) throw new Exception("Cannot open file");
            out.write(macroFromUi(selectedMacroName() == null ? "LoopMac-macro" : selectedMacroName())
                    .toJson().toString().getBytes(StandardCharsets.UTF_8));
            out.close();
            Toast.makeText(this, "Macro exported", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Export failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void readImport(Uri uri) {
        if (uri == null) return;
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) throw new Exception("Cannot open file");
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int read;
            while ((read = in.read(chunk)) != -1) buffer.write(chunk, 0, read);
            in.close();
            String json = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
            Macro imported = Macro.fromJson(new org.json.JSONObject(json));
            String base = imported.name;
            String unique = base;
            int n = 2;
            while (hasMacro(unique)) unique = base + " (" + n++ + ")";
            imported.name = unique;
            macros.add(imported);
            Store.saveMacros(this, macros);
            refreshMacroSpinner(unique);
            applyMacro(imported);
            Toast.makeText(this, "Imported " + unique, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private boolean hasMacro(String name) {
        for (Macro m : macros) if (m.name.equals(name)) return true;
        return false;
    }

    // ---------- Actions ----------

    private void addTap(Intent data) {
        Step s = new Step();
        s.type = Step.TAP;
        s.x = data.getIntExtra("x", 0);
        s.y = data.getIntExtra("y", 0);
        steps.add(s);
        saveAndRefresh();
    }

    private void durationDialog(String title, final Step step, int fallback) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(fallback));
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        step.durationMs = Math.max(20, parseInt(input.getText().toString(), 400));
                        steps.add(step);
                        saveAndRefresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void addTextDialog() {
        final EditText input = new EditText(this);
        input.setHint("Text to type");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(2);
        new AlertDialog.Builder(this)
                .setTitle("Type text into the focused field")
                .setView(input)
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        Step s = new Step();
                        s.type = Step.TEXT;
                        s.text = input.getText().toString();
                        steps.add(s);
                        saveAndRefresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void addMessageDialog() {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(dp(20), dp(10), dp(20), dp(6));

        final EditText text = new EditText(this);
        text.setHint("Message to send");
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        text.setMinLines(2);
        wrapper.addView(text);

        final EditText count = new EditText(this);
        count.setHint("Times to send (1-50)");
        count.setInputType(InputType.TYPE_CLASS_NUMBER);
        count.setText("5");
        wrapper.addView(count);

        final EditText gap = new EditText(this);
        gap.setHint("Gap between sends in ms");
        gap.setInputType(InputType.TYPE_CLASS_NUMBER);
        gap.setText("150");
        wrapper.addView(gap);

        TextView tip = new TextView(this);
        tip.setText("Auto-detects the Send button by its label. You can also pick its exact position.");
        tip.setTextSize(11);
        tip.setTextColor(MUTED);
        tip.setPadding(0, dp(6), 0, dp(8));
        wrapper.addView(tip);

        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button pick = smallOutline("Pick send point", new View.OnClickListener() {
            public void onClick(View v) {
                if (text.getText().toString().trim().isEmpty()) {
                    Toast.makeText(MainActivity.this, "Enter the message first", Toast.LENGTH_SHORT).show();
                    return;
                }
                pendingMessage = messageStepFrom(text, count, gap);
                holder[0].dismiss();
                startActivityForResult(new Intent(MainActivity.this, PickPointActivity.class), REQ_PICK_SEND);
            }
        });
        Button cancel = smallOutline("Cancel", new View.OnClickListener() {
            public void onClick(View v) { holder[0].dismiss(); }
        });
        Button add = smallOutline("Add", new View.OnClickListener() {
            public void onClick(View v) {
                if (text.getText().toString().trim().isEmpty()) {
                    Toast.makeText(MainActivity.this, "Enter the message first", Toast.LENGTH_SHORT).show();
                    return;
                }
                holder[0].dismiss();
                confirmMessage(messageStepFrom(text, count, gap));
            }
        });
        actions.addView(pick, lp(1));
        actions.addView(cancel, lp(1));
        actions.addView(add, lp(1));
        wrapper.addView(actions, new LinearLayout.LayoutParams(MATCH, WRAP));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Message burst")
                .setView(wrapper)
                .create();
        holder[0] = dialog;
        dialog.show();
    }

    private Step messageStepFrom(EditText text, EditText count, EditText gap) {
        Step s = new Step();
        s.type = Step.MESSAGE;
        s.text = text.getText().toString();
        s.msgCount = Math.max(1, Math.min(50, parseInt(count.getText().toString(), 5)));
        s.msgDelayMs = Math.max(20, parseInt(gap.getText().toString(), 150));
        return s;
    }

    private void confirmMessage(final Step step) {
        new AlertDialog.Builder(this)
                .setTitle("Use responsibly")
                .setMessage("This step types the same message and taps Send repeatedly, up to 50 times. "
                        + "Only use it in chats you own or where everyone has agreed to it.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("I understand, add", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        steps.add(step);
                        saveAndRefresh();
                    }
                })
                .show();
    }

    private void addFlashDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(4));
        final String[] modes = {"Turn ON", "Turn OFF", "Blink (on then off)"};
        final Spinner spinner = new Spinner(this);
        spinner.setAdapter(new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_dropdown_item, modes));
        spinner.setSelection(Step.FLASH_BLINK);
        box.addView(spinner);
        final EditText ms = new EditText(this);
        ms.setHint("Blink length in ms");
        ms.setInputType(InputType.TYPE_CLASS_NUMBER);
        ms.setText("400");
        box.addView(ms);
        new AlertDialog.Builder(this)
                .setTitle("Flashlight action")
                .setView(box)
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        Step s = new Step();
                        s.type = Step.FLASH;
                        s.flashMode = spinner.getSelectedItemPosition();
                        s.flashMs = Math.max(20, parseInt(ms.getText().toString(), 400));
                        steps.add(s);
                        saveAndRefresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void addWaitDialog() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText("500");
        new AlertDialog.Builder(this)
                .setTitle("Wait for how many milliseconds?")
                .setView(input)
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        Step s = new Step();
                        s.type = Step.WAIT;
                        s.waitMs = Math.max(0, parseInt(input.getText().toString(), 500));
                        steps.add(s);
                        saveAndRefresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void addAppDialog() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> found = pm.queryIntentActivities(main, 0);
        Collections.sort(found, new ResolveInfo.DisplayNameComparator(pm));
        final ArrayList<String> packages = new ArrayList<String>();
        CharSequence[] names = new CharSequence[found.size()];
        for (int i = 0; i < found.size(); i++) {
            ResolveInfo r = found.get(i);
            names[i] = r.loadLabel(pm).toString();
            packages.add(r.activityInfo.packageName);
        }
        if (names.length == 0) {
            Toast.makeText(this, "No apps found", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Choose an app to open")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        Step s = new Step();
                        s.type = Step.OPEN;
                        s.pkg = packages.get(which);
                        s.name = names[which].toString();
                        steps.add(s);
                        saveAndRefresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptName(String title, String initial, final NameCallback callback) {
        final EditText input = new EditText(this);
        input.setText(initial);
        input.setSelection(initial.length());
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        callback.onName(input.getText().toString().trim());
                    }
                })
                .show();
    }

    // ---------- Runtime ----------

    private void askPermissions() {
        ArrayList<String> needed = new ArrayList<String>();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!needed.isEmpty()) requestPermissions(needed.toArray(new String[0]), REQ_PERMS);
    }

    private boolean accessibilityOn() {
        try {
            String enabled = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null) return false;
            return enabled.contains(getPackageName() + "/" + MacroAccessibilityService.class.getName())
                    || enabled.contains(getPackageName() + "/.MacroAccessibilityService");
        } catch (Exception e) {
            return false;
        }
    }

    private void toggleLoop() {
        if (steps.isEmpty()) {
            Toast.makeText(this, "Add at least one action first", Toast.LENGTH_SHORT).show();
            return;
        }
        saveSettings();
        if (!accessibilityOn()) {
            Toast.makeText(this, "Enable LoopMac in Accessibility settings first", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }
        if (floatingSwitch.isChecked() && Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow the overlay permission for floating controls", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            askPermissions();
            Toast.makeText(this, "Camera permission is needed for flashlight steps", Toast.LENGTH_LONG).show();
            return;
        }
        Intent svc = new Intent(this, MacroService.class);
        svc.setAction(MacroService.ACTION_START);
        startServiceCompat(svc);
        startButton.setText("STOP LOOP");
        styleButton(startButton, Color.WHITE, RED, RED);
    }

    private void resetStartButton() {
        if (startButton == null) return;
        startButton.setText("START LOOP");
        styleButton(startButton, Color.WHITE, PRIMARY, PRIMARY);
    }

    private void startServiceCompat(Intent intent) {
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
        else startService(intent);
    }

    private void saveAndRefresh() {
        saveSettings();
        Store.saveSteps(this, steps);
        refreshSteps();
        updateText();
    }

    private void refreshSteps() {
        stepBox.removeAllViews();
        stepCountText.setText(steps.size() + (steps.size() == 1 ? " step" : " steps"));
        if (steps.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No actions yet — add one below.");
            empty.setTextColor(MUTED);
            empty.setTextSize(13);
            empty.setPadding(dp(4), dp(10), dp(4), dp(10));
            stepBox.addView(empty);
            return;
        }
        for (int i = 0; i < steps.size(); i++) {
            final int index = i;
            final Step step = steps.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(6), dp(5), dp(2), dp(5));
            row.addView(badge(iconFor(step), tintFor(step), dp(30)));

            TextView desc = new TextView(this);
            desc.setText("  " + step.describe());
            desc.setTextSize(13);
            desc.setTextColor(TEXT);
            desc.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP, 1f));
            row.addView(desc);
            row.addView(ghostButton("↑", new View.OnClickListener() {
                public void onClick(View v) { move(index, -1); }
            }));
            row.addView(ghostButton("↓", new View.OnClickListener() {
                public void onClick(View v) { move(index, 1); }
            }));
            row.addView(ghostButton("×", new View.OnClickListener() {
                public void onClick(View v) {
                    steps.remove(index);
                    saveAndRefresh();
                }
            }));
            if (i > 0) {
                View line = new View(this);
                line.setBackgroundColor(BORDER);
                stepBox.addView(line, new LinearLayout.LayoutParams(MATCH, 1));
            }
            stepBox.addView(row);
        }
    }

    private void move(int index, int delta) {
        int target = index + delta;
        if (target < 0 || target >= steps.size()) return;
        Step tmp = steps.get(index);
        steps.set(index, steps.get(target));
        steps.set(target, tmp);
        saveAndRefresh();
    }

    private void updateText() {
        if (statusText == null) return;
        boolean acc = accessibilityOn();
        boolean overlay = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
        boolean cam = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
        accessChip.set(acc, acc ? "ON" : "OFF");
        overlayChip.set(overlay, overlay ? "ON" : "OFF");
        cameraChip.set(cam, cam ? "ON" : "OFF");

        boolean active = MacroService.isActive();
        boolean paused = MacroService.isPaused();
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(active ? (paused ? AMBER : GREEN) : PRIMARY);
        statusDot.setBackground(dot);

        String rounds = loopField.getText().toString().trim().equals("0") ? "∞ loops"
                : loopField.getText().toString() + " loops";
        String state = active ? (paused ? "PAUSED" : "RUNNING") : "READY";
        String timing = SPEED_LABELS[speedSpinner.getSelectedItemPosition()]
                + (parseInt(jitterField.getText().toString(), 0) > 0 ? " · jitter on" : "");
        statusText.setText(state + " · " + rounds + " · " + steps.size() + " actions · " + timing
                + "\n" + lastLog);
    }

    // ---------- Helpers ----------

    private static String formatTime(long ms) {
        if (ms < 1000) return ms + "ms";
        long seconds = ms / 1000;
        if (seconds < 60) return seconds + "s";
        return (seconds / 60) + "m " + (seconds % 60) + "s";
    }

    private LinearLayout tileRow(View first) {
        LinearLayout r = row();
        r.setPadding(0, dp(8), 0, 0);
        r.addView(first, lp(1));
        return r;
    }

    private LinearLayout tileRow(View first, View second) {
        LinearLayout r = tileRow(first);
        r.addView(second, lp(1));
        return r;
    }

    private LinearLayout tile(String icon, String label, View.OnClickListener listener) {
        return tile(icon, label, listener, false);
    }

    private LinearLayout tile(String icon, String label, View.OnClickListener listener, boolean wide) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(12), dp(8), dp(12));
        setRounded(t, 0xFFFAFAFF, BORDER, dp(14));
        t.setOnClickListener(listener);
        TextView i = new TextView(this);
        i.setText(icon);
        i.setTextSize(20);
        i.setTextColor(PRIMARY);
        t.addView(i);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(12);
        l.setTextColor(TEXT);
        l.setPadding(0, dp(4), 0, 0);
        t.addView(l);
        if (wide) t.setLayoutParams(lp(1));
        return t;
    }

    private LinearLayout labeledRow(String label, EditText input, String suffix) {
        LinearLayout r = row();
        r.setPadding(0, dp(4), 0, dp(4));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(13);
        t.setTextColor(TEXT);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP, 1f));
        r.addView(t);
        input.setLayoutParams(new LinearLayout.LayoutParams(dp(72), WRAP));
        r.addView(input);
        TextView unit = new TextView(this);
        unit.setText(" " + suffix);
        unit.setTextSize(11);
        unit.setTextColor(MUTED);
        r.addView(unit);
        return r;
    }

    private String iconFor(Step step) {
        switch (step.type) {
            case Step.TAP: return "◎";
            case Step.FLASH: return "☀";
            case Step.OPEN: return "↗";
            case Step.SWIPE: return "⇢";
            case Step.LONG_PRESS: return "◉";
            case Step.TEXT: return "T";
            case Step.MESSAGE: return "✉";
            default: return "◷";
        }
    }

    private int tintFor(Step step) {
        switch (step.type) {
            case Step.TAP: return PRIMARY;
            case Step.FLASH: return AMBER;
            case Step.OPEN: return GREEN;
            case Step.SWIPE: return TEAL;
            case Step.LONG_PRESS: return PURPLE;
            case Step.TEXT: return PRIMARY_DARK;
            case Step.MESSAGE: return TEAL;
            default: return MUTED;
        }
    }

    private TextView badge(String text, int color, int size) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(12);
        b.setTextColor(color);
        b.setGravity(Gravity.CENTER);
        b.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor((color & 0x00FFFFFF) | 0x1A000000);
        b.setBackground(bg);
        return b;
    }

    private interface NameCallback {
        void onName(String name);
    }

    private static int parseInt(String text, int def) {
        try {
            return Integer.parseInt(text.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private LinearLayout.LayoutParams lp(float weight) {
        return new LinearLayout.LayoutParams(0, WRAP, weight);
    }

    private EditText field(String hint, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(inputType);
        e.setTextSize(13);
        e.setTextColor(TEXT);
        e.setPadding(dp(8), dp(6), dp(8), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFF5F6FA);
        bg.setCornerRadius(dp(10));
        e.setBackground(bg);
        return e;
    }

    private LinearLayout card(String title, String subtitle) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, WRAP);
        params.setMargins(0, dp(12), 0, 0);
        card.setLayoutParams(params);
        setRounded(card, SURFACE, BORDER, dp(18));
        card.setElevation(dp(1));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(15);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(TEXT);
        card.addView(t);
        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextSize(11);
        s.setTextColor(MUTED);
        s.setPadding(0, dp(2), 0, dp(10));
        card.addView(s);
        return card;
    }

    private void setRounded(View view, int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        d.setStroke(1, stroke);
        view.setBackground(d);
    }

    private void styleButton(Button b, int textColor, int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(14));
        d.setStroke(1, stroke);
        b.setBackground(d);
        b.setTextColor(textColor);
    }

    private Button button(String text, int textColor, int fill, int stroke, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13);
        styleButton(b, textColor, fill, stroke);
        b.setOnClickListener(listener);
        return b;
    }

    private Button smallOutline(String text, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(11);
        b.setMinimumHeight(dp(36));
        styleButton(b, PRIMARY, SURFACE, BORDER);
        b.setOnClickListener(listener);
        return b;
    }

    private Button ghostButton(String text, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(13);
        b.setMinimumWidth(dp(32));
        b.setMinimumHeight(dp(32));
        b.setPadding(dp(2), dp(2), dp(2), dp(2));
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setTextColor(MUTED);
        b.setOnClickListener(listener);
        return b;
    }

    /** Small status chip for a permission. */
    private static final class Chip {
        final LinearLayout view;
        final View dot;
        final TextView label;
        final String base;

        Chip(Activity a, String name) {
            base = name;
            view = new LinearLayout(a);
            view.setOrientation(LinearLayout.HORIZONTAL);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(dp(a, 8), dp(a, 7), dp(a, 8), dp(a, 7));
            dot = new View(a);
            dot.setLayoutParams(new LinearLayout.LayoutParams(dp(a, 7), dp(a, 7)));
            view.addView(dot);
            label = new TextView(a);
            label.setTextSize(10);
            label.setTextColor(TEXT);
            label.setPadding(dp(a, 5), 0, 0, 0);
            view.addView(label);
            set(false, "OFF");
        }

        void set(boolean ok, String status) {
            label.setText(base + " " + status);
            label.setTextColor(ok ? TEXT : MUTED);
            GradientDrawable d = new GradientDrawable();
            d.setColor(ok ? 0xFFF0FDF4 : 0xFFFFFBEB);
            d.setStroke(1, ok ? 0xFFBBF7D0 : 0xFFFDE68A);
            d.setCornerRadius(dp(view.getContext(), 20));
            view.setBackground(d);
            GradientDrawable marker = new GradientDrawable();
            marker.setShape(GradientDrawable.OVAL);
            marker.setColor(ok ? GREEN : AMBER);
            dot.setBackground(marker);
        }

        private static int dp(Context c, int value) {
            return Math.round(value * c.getResources().getDisplayMetrics().density);
        }
    }
}
