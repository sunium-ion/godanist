package io.github.suniumion.godanist.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.R as MaterialR
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.mozc.MozcDataInitializer
import io.github.suniumion.godanist.mozc.MozcSessionManager
import io.github.suniumion.godanist.mozc.UserDictionaryInfo
import io.github.suniumion.godanist.mozc.UserDictionaryItem
import io.github.suniumion.godanist.mozc.UserDictionaryPos
import io.github.suniumion.godanist.mozc.UserDictionaryStore

class UserDictionaryActivity : AppCompatActivity() {

    private lateinit var prefs: PreferencesRepository
    private lateinit var store: UserDictionaryStore
    private lateinit var mozc: MozcSessionManager

    private lateinit var toolbar: MaterialToolbar
    private lateinit var dictHeaderBar: LinearLayout
    private lateinit var dictStatusLabel: TextView
    private lateinit var dictEnabledSwitch: MaterialSwitch
    private lateinit var searchEditText: EditText
    private lateinit var recyclerView: RecyclerView
    private lateinit var emptyTextView: TextView
    private lateinit var bottomBar: LinearLayout
    private lateinit var primaryActionBtn: MaterialButton
    private lateinit var secondaryActionBtn: MaterialButton

    private var dictionaries: List<UserDictionaryInfo> = emptyList()
    private var selectedDictId: Long? = null
    private var searchQuery: String = ""

    private val dictAdapter = DictionaryListAdapter()
    private val entryAdapter = EntryListAdapter()

    private val importFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        val dictId = selectedDictId ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        val text = runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull()
        if (text == null) {
            Toast.makeText(this, "ファイルを読み込めませんでした", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        val result = store.importTsv(dictId, text)
        mozc.reloadUserDictionary()
        reloadData()
        Toast.makeText(
            this,
            "インポート完了: 追加 ${result.addedCount}件 / スキップ ${result.skippedCount}件",
            Toast.LENGTH_SHORT,
        ).show()
    }

    private val exportFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri: Uri? ->
        val dictId = selectedDictId ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        val tsv = store.exportTsv(dictId)
        val ok = runCatching {
            contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(tsv) }
        }.isSuccess
        Toast.makeText(
            this,
            if (ok) "エクスポートしました" else "ファイルの保存に失敗しました",
            Toast.LENGTH_SHORT,
        ).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            if (savedInstanceState.containsKey(STATE_SELECTED_DICT_ID)) {
                selectedDictId = savedInstanceState.getLong(STATE_SELECTED_DICT_ID)
            }
            searchQuery = savedInstanceState.getString(STATE_SEARCH_QUERY, "")
        }

        prefs = PreferencesRepository(this)
        store = UserDictionaryStore(
            MozcDataInitializer.userDictionaryFile(this),
            isMasterEnabled = { prefs.userDictionaryEnabled },
        )
        mozc = MozcSessionManager.getInstance(this).apply { initializeAsync() }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        toolbar = MaterialToolbar(this).apply {
            title = getString(R.string.user_dict_title)
            setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
            setNavigationOnClickListener { handleBackNavigation() }
        }
        root.addView(
            toolbar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        dictHeaderBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(6))
        }
        dictStatusLabel = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        dictEnabledSwitch = MaterialSwitch(this)
        dictHeaderBar.addView(dictStatusLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        dictHeaderBar.addView(dictEnabledSwitch)
        root.addView(
            dictHeaderBar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        searchEditText = EditText(this).apply {
            hint = "読み・単語・コメントを検索"
            isSingleLine = true
            setPadding(dp(16), dp(10), dp(16), dp(10))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    searchQuery = s?.toString().orEmpty().trim()
                    renderCurrentMode()
                }
            })
        }
        root.addView(
            searchEditText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                setMargins(dp(12), dp(2), dp(12), dp(6))
            },
        )

        recyclerView = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@UserDictionaryActivity)
            setPadding(dp(12), dp(4), dp(12), dp(8))
            clipToPadding = false
        }
        root.addView(
            recyclerView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f),
        )

        emptyTextView = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(24), dp(24), dp(24), dp(24))
            visibility = View.GONE
        }
        root.addView(
            emptyTextView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f),
        )

        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
        }
        primaryActionBtn = MaterialButton(this)
        secondaryActionBtn = MaterialButton(
            this,
            null,
            MaterialR.attr.materialButtonOutlinedStyle,
        )
        bottomBar.addView(
            secondaryActionBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            },
        )
        bottomBar.addView(
            primaryActionBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            },
        )
        root.addView(
            bottomBar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    handleBackNavigation()
                }
            },
        )

        setContentView(root)
        reloadData()
    }

    private fun handleBackNavigation() {
        if (selectedDictId != null) {
            selectedDictId = null
            searchQuery = ""
            searchEditText.setText("")
            renderCurrentMode()
        } else {
            finish()
        }
    }

    private fun reloadData() {
        dictionaries = store.loadDictionaries()
        if (selectedDictId != null && dictionaries.none { it.id == selectedDictId }) {
            selectedDictId = null
        }
        renderCurrentMode()
    }

    private fun renderCurrentMode() {
        val dict = selectedDictId?.let { id -> dictionaries.firstOrNull { it.id == id } }
        if (dict == null) {
            toolbar.title = getString(R.string.user_dict_title)
            dictHeaderBar.visibility = View.GONE
            searchEditText.visibility = View.GONE
            secondaryActionBtn.visibility = View.GONE
            primaryActionBtn.text = "新規辞書を作成"
            primaryActionBtn.setOnClickListener { showCreateDictionaryDialog() }

            if (recyclerView.adapter !== dictAdapter) {
                recyclerView.adapter = dictAdapter
            }
            dictAdapter.notifyDataSetChanged()
            emptyTextView.text = "辞書がありません。「新規辞書を作成」から追加してください。"
            emptyTextView.visibility = if (dictionaries.isEmpty()) View.VISIBLE else View.GONE
            recyclerView.visibility = if (dictionaries.isEmpty()) View.GONE else View.VISIBLE
        } else {
            toolbar.title = dict.name
            dictHeaderBar.visibility = View.VISIBLE
            dictStatusLabel.text = if (dict.enabled) "この辞書は有効です" else "この辞書は無効です"
            dictEnabledSwitch.setOnCheckedChangeListener(null)
            dictEnabledSwitch.isChecked = dict.enabled
            dictEnabledSwitch.setOnCheckedChangeListener { _, isChecked ->
                dictionaries = store.setDictionaryEnabled(dict.id, isChecked)
                mozc.reloadUserDictionary()
                renderCurrentMode()
            }

            searchEditText.visibility = View.VISIBLE
            secondaryActionBtn.visibility = View.VISIBLE
            secondaryActionBtn.text = "入出力 (TSV)"
            secondaryActionBtn.setOnClickListener { showImportExportMenuDialog(dict) }

            primaryActionBtn.text = getString(R.string.user_dict_add)
            primaryActionBtn.setOnClickListener { showEntryEditorDialog(dict.id, null, null) }

            val filtered = filteredEntries(dict)
            if (recyclerView.adapter !== entryAdapter) {
                recyclerView.adapter = entryAdapter
            }
            entryAdapter.submit(dict.id, filtered)
            emptyTextView.text = if (searchQuery.isEmpty()) {
                getString(R.string.user_dict_empty)
            } else {
                "「$searchQuery」に一致する単語はありません"
            }
            emptyTextView.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
            recyclerView.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    private fun filteredEntries(dict: UserDictionaryInfo): List<Pair<Int, UserDictionaryItem>> {
        val indexed = dict.entries.mapIndexed { idx, item -> idx to item }
        if (searchQuery.isEmpty()) return indexed
        val q = searchQuery.lowercase()
        return indexed.filter { (_, item) ->
            item.reading.lowercase().contains(q) ||
                item.word.lowercase().contains(q) ||
                item.comment.lowercase().contains(q) ||
                UserDictionaryPos.labelOf(item.pos).contains(q)
        }
    }

    private fun showCreateDictionaryDialog() {
        val input = EditText(this).apply {
            hint = "辞書名（例: 専門用語、顔文字）"
            isSingleLine = true
        }
        val box = paddedBox(input)
        MaterialAlertDialogBuilder(this)
            .setTitle("新規辞書を作成")
            .setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val created = store.createDictionary(input.text.toString())
                mozc.reloadUserDictionary()
                dictionaries = store.loadDictionaries()
                selectedDictId = created.id
                renderCurrentMode()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showDictionaryActionsDialog(dict: UserDictionaryInfo) {
        val actions = arrayOf("名前を変更", "辞書を削除")
        MaterialAlertDialogBuilder(this)
            .setTitle(dict.name)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> showRenameDictionaryDialog(dict)
                    1 -> confirmDeleteDictionaryDialog(dict)
                }
            }
            .show()
    }

    private fun showRenameDictionaryDialog(dict: UserDictionaryInfo) {
        val input = EditText(this).apply {
            setText(dict.name)
            setSelection(dict.name.length)
            isSingleLine = true
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("辞書名を変更")
            .setView(paddedBox(input))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    dictionaries = store.renameDictionary(dict.id, name)
                    mozc.reloadUserDictionary()
                    renderCurrentMode()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmDeleteDictionaryDialog(dict: UserDictionaryInfo) {
        MaterialAlertDialogBuilder(this)
            .setTitle("辞書を削除")
            .setMessage("「${dict.name}」（${dict.entries.size}語）を削除しますか？")
            .setPositiveButton("削除") { _, _ ->
                dictionaries = store.deleteDictionary(dict.id)
                mozc.reloadUserDictionary()
                if (selectedDictId == dict.id) selectedDictId = null
                renderCurrentMode()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showEntryEditorDialog(
        dictId: Long,
        editIndex: Int?,
        existing: UserDictionaryItem?,
    ) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(16)
            setPadding(p, p, p, p)
        }
        val readingEt = EditText(this).apply {
            hint = getString(R.string.user_dict_reading)
            setText(existing?.reading.orEmpty())
            isSingleLine = true
        }
        val wordEt = EditText(this).apply {
            hint = getString(R.string.user_dict_word)
            setText(existing?.word.orEmpty())
            isSingleLine = true
        }
        val posLabel = TextView(this).apply {
            text = getString(R.string.user_dict_pos)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(4), dp(8), 0, dp(2))
        }
        val posOptions = UserDictionaryPos.options
        val posSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@UserDictionaryActivity,
                android.R.layout.simple_spinner_dropdown_item,
                posOptions.map { it.label },
            )
            if (existing != null) {
                setSelection(UserDictionaryPos.indexOf(existing.pos))
            }
        }
        val commentEt = EditText(this).apply {
            hint = "コメント（任意）"
            setText(existing?.comment.orEmpty())
            isSingleLine = true
        }

        box.addView(wordEt)
        box.addView(readingEt)
        box.addView(posLabel)
        box.addView(posSpinner)
        box.addView(commentEt)

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) R.string.user_dict_add else R.string.user_dict_edit)
            .setView(box)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)

        if (existing != null && editIndex != null) {
            builder.setNeutralButton("削除") { _, _ ->
                dictionaries = store.deleteEntryAt(dictId, editIndex)
                mozc.reloadUserDictionary()
                renderCurrentMode()
            }
        }
        val dialog = builder.create()
        dialog.show()
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val reading = readingEt.text.toString().trim()
            val word = wordEt.text.toString().trim()
            if (reading.isEmpty() || word.isEmpty()) {
                Toast.makeText(this, "読みと単語を入力してください", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val posIdx = posSpinner.selectedItemPosition.coerceIn(0, posOptions.lastIndex)
            val item = UserDictionaryItem(
                reading = reading,
                word = word,
                pos = posOptions[posIdx].pos,
                comment = commentEt.text.toString().trim(),
            )
            dictionaries = store.addOrUpdateEntry(dictId, item, editIndex)
            mozc.reloadUserDictionary()
            renderCurrentMode()
            dialog.dismiss()
        }
    }

    private fun showImportExportMenuDialog(dict: UserDictionaryInfo) {
        val options = arrayOf(
            "ファイルからインポート (.txt / .tsv)",
            "テキストを貼り付けてインポート",
            "ファイルへエクスポート (.txt)",
            "クリップボードへコピー",
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("${dict.name} - 入出力")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> importFileLauncher.launch(arrayOf("text/*", "text/plain", "text/tab-separated-values", "application/octet-stream"))
                    1 -> showPasteTsvDialog(dict)
                    2 -> exportFileLauncher.launch("${dict.name}.txt")
                    3 -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(dict.name, store.exportTsv(dict.id)))
                        Toast.makeText(this, "クリップボードにコピーしました", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun showPasteTsvDialog(dict: UserDictionaryInfo) {
        val tsvInput = EditText(this).apply {
            minLines = 6
            hint = "よみ\t単語\t名詞\tコメント"
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("TSV テキストインポート")
            .setView(paddedBox(tsvInput))
            .setPositiveButton(R.string.user_dict_import) { _, _ ->
                val result = store.importTsv(dict.id, tsvInput.text.toString())
                mozc.reloadUserDictionary()
                reloadData()
                Toast.makeText(
                    this,
                    "追加 ${result.addedCount}件 / スキップ ${result.skippedCount}件",
                    Toast.LENGTH_SHORT,
                ).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun paddedBox(child: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val p = dp(16)
        setPadding(p, p, p, p)
        addView(child)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private inner class DictionaryListAdapter : RecyclerView.Adapter<DictionaryListAdapter.Holder>() {

        inner class Holder(
            val card: MaterialCardView,
            val title: TextView,
            val subtitle: TextView,
            val enabledSwitch: MaterialSwitch,
        ) : RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val card = MaterialCardView(parent.context).apply {
                radius = dp(12).toFloat()
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT,
                ).apply {
                    bottomMargin = dp(8)
                }
            }
            val row = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(12), dp(12), dp(12))
            }
            val textCol = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
            }
            val title = TextView(parent.context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val subtitle = TextView(parent.context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                alpha = 0.72f
            }
            textCol.addView(title)
            textCol.addView(subtitle)
            row.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val sw = MaterialSwitch(parent.context)
            row.addView(sw)
            card.addView(row)
            return Holder(card, title, subtitle, sw)
        }

        override fun getItemCount(): Int = dictionaries.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val dict = dictionaries[position]
            holder.title.text = dict.name
            holder.subtitle.text = "${dict.entries.size}語 ・ ${if (dict.enabled) "有効" else "無効"}"
            holder.enabledSwitch.setOnCheckedChangeListener(null)
            holder.enabledSwitch.isChecked = dict.enabled
            holder.enabledSwitch.setOnCheckedChangeListener { _, isChecked ->
                dictionaries = store.setDictionaryEnabled(dict.id, isChecked)
                mozc.reloadUserDictionary()
                holder.subtitle.text = "${dict.entries.size}語 ・ ${if (isChecked) "有効" else "無効"}"
            }
            holder.card.setOnClickListener {
                selectedDictId = dict.id
                searchQuery = ""
                searchEditText.setText("")
                renderCurrentMode()
            }
            holder.card.setOnLongClickListener {
                showDictionaryActionsDialog(dict)
                true
            }
        }
    }

    private inner class EntryListAdapter : RecyclerView.Adapter<EntryListAdapter.Holder>() {

        private var dictId: Long = 0L
        private var rows: List<Pair<Int, UserDictionaryItem>> = emptyList()

        fun submit(dictId: Long, rows: List<Pair<Int, UserDictionaryItem>>) {
            this.dictId = dictId
            this.rows = rows
            notifyDataSetChanged()
        }

        inner class Holder(
            val card: MaterialCardView,
            val mainText: TextView,
            val metaText: TextView,
        ) : RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val card = MaterialCardView(parent.context).apply {
                radius = dp(10).toFloat()
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT,
                ).apply {
                    bottomMargin = dp(6)
                }
            }
            val col = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(10), dp(14), dp(10))
            }
            val mainText = TextView(parent.context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val metaText = TextView(parent.context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                alpha = 0.72f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            col.addView(mainText)
            col.addView(metaText)
            card.addView(col)
            return Holder(card, mainText, metaText)
        }

        override fun getItemCount(): Int = rows.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val (origIndex, item) = rows[position]
            holder.mainText.text = "${item.reading}  →  ${item.word}"
            val posLabel = UserDictionaryPos.labelOf(item.pos)
            holder.metaText.text = if (item.comment.isNotEmpty()) {
                "$posLabel ・ ${item.comment}"
            } else {
                posLabel
            }
            holder.card.setOnClickListener {
                showEntryEditorDialog(dictId, origIndex, item)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        selectedDictId?.let { outState.putLong(STATE_SELECTED_DICT_ID, it) }
        outState.putString(STATE_SEARCH_QUERY, searchQuery)
    }

    companion object {
        private const val STATE_SELECTED_DICT_ID = "selected_dict_id"
        private const val STATE_SEARCH_QUERY = "search_query"
    }
}
