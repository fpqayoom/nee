package com.adiraimaji.customkeyboard.editor;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import com.adiraimaji.customkeyboard.R;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;

/** Visual editor for keyboard layouts. Rows and keys are shown as buttons,
    the selected key is edited in the inspector, and the preview draws the
    whole layout. Every change goes through [EditorController], so undo and
    redo cover all of them.

    Edits typed into the inspector are only applied by its Apply button. Any
    other action redraws the inspector from the layout, so unapplied text is
    discarded. */
public final class LayoutEditorActivity extends AppCompatActivity
{
  /** Optional intent extra: "qwerty" or "blank" (default). */
  public static final String EXTRA_TEMPLATE = "template";

  private static final Charset UTF8 = Charset.forName("UTF-8");
  private static final String[] SLOT_NAMES = {
    "tap (key0)", "north-west (key1)", "north-east (key2)", "south-west (key3)",
    "south-east (key4)", "west (key5)", "east (key6)", "north (key7)", "south (key8)"
  };

  private interface Action
  {
    void run() throws EditorController.EditException;
  }

  private EditorController _c;
  private int _row = 0, _key = 0;
  /** A message to show above the editor until the next action. */
  private String _notice = null;

  private TextView _banner;
  private LinearLayout _grid;
  private LinearLayout _inspector;
  private KeyPreviewView _preview;
  private EditText _name, _script, _row_scale;
  private final EditText[] _slots = new EditText[LayoutModel.SLOTS];
  private EditText _width, _shift;
  private Spinner _slot_pick;
  private String _export_text = null;

  private final ActivityResultLauncher<String> _create =
    registerForActivityResult(new ActivityResultContracts.CreateDocument("*/*"),
        this::on_create_result);
  private final ActivityResultLauncher<String[]> _open =
    registerForActivityResult(new ActivityResultContracts.OpenDocument(),
        this::on_open_result);

  @Override
  protected void onCreate(Bundle saved)
  {
    super.onCreate(saved);
    setContentView(R.layout.activity_layout_editor);
    MaterialToolbar toolbar = findViewById(R.id.editor_toolbar);
    setSupportActionBar(toolbar);
    if (getSupportActionBar() != null)
      getSupportActionBar().setDisplayHomeAsUpEnabled(true);
    setTitle(R.string.editor_title);

    _banner = findViewById(R.id.editor_banner);
    _grid = findViewById(R.id.editor_grid);
    _inspector = findViewById(R.id.editor_inspector);
    _preview = findViewById(R.id.editor_preview);
    _name = findViewById(R.id.editor_name);
    _script = findViewById(R.id.editor_script);
    _row_scale = findViewById(R.id.editor_row_scale);

    build_inspector();
    bind_actions();

    String t = getIntent().getStringExtra(EXTRA_TEMPLATE);
    _c = new EditorController(EditorController.template(t == null ? "blank" : t));
    refresh();
  }

  @Override
  public boolean onCreateOptionsMenu(Menu menu)
  {
    getMenuInflater().inflate(R.menu.layout_editor, menu);
    return true;
  }

  @Override
  public boolean onPrepareOptionsMenu(Menu menu)
  {
    MenuItem undo = menu.findItem(R.id.menu_undo);
    MenuItem redo = menu.findItem(R.id.menu_redo);
    if (undo != null) undo.setEnabled(_c.can_undo());
    if (redo != null) redo.setEnabled(_c.can_redo());
    return super.onPrepareOptionsMenu(menu);
  }

  @Override
  public boolean onOptionsItemSelected(MenuItem item)
  {
    int id = item.getItemId();
    if (id == android.R.id.home)
      finish();
    else if (id == R.id.menu_undo)
      run_history(_c.undo());
    else if (id == R.id.menu_redo)
      run_history(_c.redo());
    else if (id == R.id.menu_template_blank)
      load(EditorController.template("blank"));
    else if (id == R.id.menu_template_qwerty)
      load(EditorController.template("qwerty"));
    else if (id == R.id.menu_import)
      _open.launch(new String[] { "*/*" });
    else if (id == R.id.menu_export_xml)
      export("xml");
    else if (id == R.id.menu_export_json)
      export("json");
    else
      return super.onOptionsItemSelected(item);
    return true;
  }

  // --- Actions -----------------------------------------------------------------

  private void bind_actions()
  {
    on(R.id.btn_add_key, () -> _c.add_key(_row));
    on(R.id.btn_dup_key, () -> { _c.duplicate_key(_row, _key); _key++; });
    on(R.id.btn_del_key, () -> _c.delete_key(_row, _key));
    on(R.id.btn_key_left, () -> { _c.move_key(_row, _key, -1); _key--; });
    on(R.id.btn_key_right, () -> { _c.move_key(_row, _key, 1); _key++; });
    on(R.id.btn_add_row, () -> _c.add_row());
    on(R.id.btn_dup_row, () -> { _c.duplicate_row(_row); _row++; });
    on(R.id.btn_del_row, () -> _c.delete_row(_row));
    on(R.id.btn_row_up, () -> { _c.move_row(_row, -1); _row--; });
    on(R.id.btn_row_down, () -> { _c.move_row(_row, 1); _row++; });
    on(R.id.btn_split_row, () -> { _c.split_row(_row, _key); _row++; _key = 0; });
    on(R.id.btn_copy_key, () -> _c.copy_key(_row, _key));
    on(R.id.btn_paste_key, () -> _c.paste_key(_row, _key));
    on(R.id.btn_apply_key, () -> _c.set_key_fields(_row, _key, read_slots(),
          parse_number(_width, "Width"), parse_number(_shift, "Gap")));
    on(R.id.btn_apply_row, () -> {
      LayoutModel.Row cur = EditorController.row(_c.model(), _row);
      Float scale = parse_number(_row_scale, "Row scale");
      if (scale == null)
        throw new EditorController.EditException("Enter a row scale.");
      _c.set_row(_row, scale, cur.height, cur.row_shift);
    });
    on(R.id.btn_apply_layout, () -> _c.set_layout(
          _name.getText().toString().trim(), _script.getText().toString().trim()));
  }

  private void build_inspector()
  {
    for (int i = 0; i < LayoutModel.SLOTS; i++)
    {
      TextView label = new TextView(this);
      label.setText(SLOT_NAMES[i]);
      _inspector.addView(label);
      _slots[i] = new EditText(this);
      _slots[i].setSingleLine(true);
      _slots[i].setHint("key" + i);
      _inspector.addView(_slots[i]);
    }
    _width = number_field("Width (empty = 1)");
    _shift = number_field("Gap before key (empty = none)");

    _slot_pick = new Spinner(this);
    _slot_pick.setAdapter(new ArrayAdapter<String>(this,
          android.R.layout.simple_spinner_dropdown_item, SLOT_NAMES));
    _slot_pick.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener()
        {
          public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { }
          public void onNothingSelected(AdapterView<?> p) { }
        });
    _inspector.addView(_slot_pick);

    LinearLayout slot_row = new LinearLayout(this);
    slot_row.setOrientation(LinearLayout.HORIZONTAL);
    slot_row.addView(button(R.string.editor_copy_slot,
          () -> _c.copy_slot(_row, _key, _slot_pick.getSelectedItemPosition())));
    slot_row.addView(button(R.string.editor_paste_slot,
          () -> _c.paste_slot(_row, _key, _slot_pick.getSelectedItemPosition())));
    _inspector.addView(slot_row);
  }

  private EditText number_field(String hint)
  {
    EditText e = new EditText(this);
    e.setSingleLine(true);
    e.setHint(hint);
    e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
        | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
    _inspector.addView(e);
    return e;
  }

  private MaterialButton button(int text_res, Action a)
  {
    MaterialButton b = new MaterialButton(this);
    b.setText(text_res);
    b.setOnClickListener(v -> act(a));
    return b;
  }

  private void on(int id, Action a)
  {
    findViewById(id).setOnClickListener(v -> act(a));
  }

  /** Run one action. Errors are shown in the banner; the screen is always
      redrawn from the layout. */
  private void act(Action a)
  {
    _notice = null;
    try
    {
      a.run();
    }
    catch (EditorController.EditException e)
    {
      _notice = e.getMessage();
    }
    clamp_selection();
    refresh();
  }

  private void run_history(boolean moved)
  {
    if (!moved)
      Toast.makeText(this, R.string.editor_nothing_to_undo, Toast.LENGTH_SHORT).show();
    clamp_selection();
    refresh();
  }

  private void load(LayoutModel m)
  {
    _c.replace(m);
    _row = 0;
    _key = 0;
    _notice = null;
    refresh();
  }

  private void clamp_selection()
  {
    LayoutModel m = _c.model();
    if (m.rows.isEmpty())
    {
      _row = 0;
      _key = 0;
      return;
    }
    _row = Math.max(0, Math.min(_row, m.rows.size() - 1));
    int n = m.rows.get(_row).keys.size();
    _key = Math.max(0, Math.min(_key, n - 1));
  }

  // --- Drawing -------------------------------------------------------------

  private void refresh()
  {
    LayoutModel m = _c.model();
    build_grid(m);
    fill_inspector(m);
    _preview.show(m, _row, _key);
    show_banner();
    invalidateOptionsMenu();
  }

  private void show_banner()
  {
    StringBuilder b = new StringBuilder();
    if (_notice != null)
      b.append(_notice);
    for (String p : _c.problems())
    {
      if (b.length() > 0) b.append('\n');
      b.append(p);
    }
    if (b.length() == 0)
      _banner.setVisibility(View.GONE);
    else
    {
      _banner.setText(b.toString());
      _banner.setVisibility(View.VISIBLE);
    }
  }

  private void build_grid(LayoutModel m)
  {
    _grid.removeAllViews();
    int h = dp(48);
    for (int r = 0; r < m.rows.size(); r++)
    {
      LayoutModel.Row row = m.rows.get(r);
      LinearLayout line = new LinearLayout(this);
      line.setOrientation(LinearLayout.HORIZONTAL);
      for (int k = 0; k < row.keys.size(); k++)
      {
        LayoutModel.Key key = row.keys.get(k);
        if (key.shift != null && key.shift > 0f)
          line.addView(new View(this), new LinearLayout.LayoutParams(0, 1, key.shift));
        MaterialButton b = new MaterialButton(this);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setAllCaps(false);
        b.setText(key.slots[0] == null ? "\u00B7" : key.slots[0]);
        boolean selected = (r == _row && k == _key);
        b.setAlpha(selected ? 1f : 0.6f);
        final int rr = r, kk = k;
        b.setOnClickListener(v -> {
          _row = rr;
          _key = kk;
          refresh();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, h,
            key.width == null ? 1f : key.width);
        lp.setMargins(dp(2), dp(2), dp(2), dp(2));
        line.addView(b, lp);
      }
      _grid.addView(line, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }
    if (m.rows.isEmpty())
    {
      TextView empty = new TextView(this);
      empty.setText(R.string.editor_empty);
      _grid.addView(empty);
    }
  }

  private void fill_inspector(LayoutModel m)
  {
    _name.setText(m.name);
    _script.setText(m.script);
    boolean has_row = _row < m.rows.size();
    _row_scale.setText(has_row ? LayoutXml.fmt(m.rows.get(_row).scale) : "");
    boolean has_key = has_row && _key < m.rows.get(_row).keys.size();
    LayoutModel.Key key = has_key ? m.rows.get(_row).keys.get(_key) : null;
    for (int i = 0; i < LayoutModel.SLOTS; i++)
      _slots[i].setText(key != null && key.slots[i] != null ? key.slots[i] : "");
    _width.setText(key != null && key.width != null ? LayoutXml.fmt(key.width) : "");
    _shift.setText(key != null && key.shift != null ? LayoutXml.fmt(key.shift) : "");
  }

  // --- Input helpers ---------------------------------------------------------

  private String[] read_slots()
  {
    String[] s = new String[LayoutModel.SLOTS];
    for (int i = 0; i < LayoutModel.SLOTS; i++)
      s[i] = _slots[i].getText().toString();
    return s;
  }

  /** A number from [e], or [null] when the field is empty. */
  private Float parse_number(EditText e, String what) throws EditorController.EditException
  {
    String t = e.getText().toString().trim();
    if (t.length() == 0)
      return null;
    try
    {
      return Float.parseFloat(t);
    }
    catch (NumberFormatException ex)
    {
      throw new EditorController.EditException(what + " must be a number.");
    }
  }

  private int dp(int v)
  {
    return Math.round(v * getResources().getDisplayMetrics().density);
  }

  // --- Import and export -----------------------------------------------------

  private void export(String format)
  {
    try
    {
      _export_text = EditorController.export_text(_c.model(), format);
      _create.launch(file_name(format));
    }
    catch (EditorController.EditException e)
    {
      _notice = e.getMessage();
      refresh();
    }
  }

  private String file_name(String format)
  {
    String base = _c.model().name.replaceAll("[^A-Za-z0-9_-]+", "_");
    if (base.length() == 0) base = "layout";
    return base + "." + format;
  }

  private void on_create_result(Uri uri)
  {
    if (uri == null || _export_text == null)
      return;
    try (OutputStream out = getContentResolver().openOutputStream(uri))
    {
      if (out == null)
        throw new IOException("The file could not be opened for writing.");
      out.write(_export_text.getBytes(UTF8));
      Toast.makeText(this, R.string.editor_saved, Toast.LENGTH_SHORT).show();
    }
    catch (IOException e)
    {
      _notice = "Could not save the file: " + e.getMessage();
      refresh();
    }
    finally
    {
      _export_text = null;
    }
  }

  private void on_open_result(Uri uri)
  {
    if (uri == null)
      return;
    try
    {
      LayoutModel m = EditorController.parse(read_text(uri));
      load(m);
      Toast.makeText(this, R.string.editor_imported, Toast.LENGTH_SHORT).show();
    }
    catch (IOException | LayoutXml.FormatException e)
    {
      _notice = "Could not import: " + e.getMessage();
      refresh();
    }
  }

  private String read_text(Uri uri) throws IOException
  {
    InputStream in = getContentResolver().openInputStream(uri);
    if (in == null)
      throw new IOException("The file could not be opened.");
    try
    {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) > 0)
        bytes.write(buf, 0, n);
      return new String(bytes.toByteArray(), UTF8);
    }
    finally
    {
      in.close();
    }
  }
}
