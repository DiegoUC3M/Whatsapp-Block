package com.diegouc3m.whatsappblock

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doOnTextChanged
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.diegouc3m.whatsappblock.BlockedContactsRepository.AddResult
import com.diegouc3m.whatsappblock.BlockedContactsRepository.DuplicateResult
import com.diegouc3m.whatsappblock.BlockedContactsRepository.RenameResult
import com.diegouc3m.whatsappblock.databinding.ActivityMainBinding
import com.diegouc3m.whatsappblock.databinding.DialogRenameRuleBinding
import com.diegouc3m.whatsappblock.ui.ContactListAdapter
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import java.text.Normalizer
import java.util.Date
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {
    private companion object {
        val accentedLatin = Regex("(\\p{sc=Latin})\\p{M}+")

        fun String.withoutAccents(): String =
            Normalizer.normalize(
                Normalizer.normalize(this, Normalizer.Form.NFD).replace(accentedLatin, "$1"),
                Normalizer.Form.NFC
            )
    }

    enum class RuleFilter {
        ALL,
        ENABLED,
        DISABLED,
        BLOCKED_NOW
    }

    class RuleListState : ViewModel() {
        val expandedContacts = mutableSetOf<String>()
        var filter: RuleFilter = RuleFilter.ALL
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: ContactListAdapter
    private val ruleListState by lazy { ViewModelProvider(this)[RuleListState::class.java] }
    private val refreshAfterPause = Runnable { refreshServiceStatus() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
        BlockedContactsRepository.migrateGlobalScheduleIfNeeded(this)
        BlockedContactsRepository.removeLegacyAvatarData(this)
        setupRecyclerView()
        setupListeners()
    }

    override fun onResume() {
        super.onResume()
        refreshServiceStatus()
        refreshContactList()
        adapter.resumeUsageUpdates()
    }

    override fun onStop() {
        binding.root.removeCallbacks(refreshAfterPause)
        adapter.pauseUsageUpdates()
        super.onStop()
    }

    private fun setupRecyclerView() {
        adapter = ContactListAdapter(
            ::confirmDeleteContact, ::showRenameContact, ::showDuplicateContact,
            ruleListState.expandedContacts,
            onBlockingEnabledChanged = { contact ->
                refreshContactList(keepVisibleExpanded = true, forceEvaluateContact = contact)
            },
            onRuleStateChanged = { contact ->
                if (ruleListState.filter == RuleFilter.BLOCKED_NOW) {
                    refreshContactList(keepVisibleExpanded = true, forceEvaluateContact = contact)
                }
            }
        ) {
            if (binding.tvPauseUntil.isVisible && !ConsentStore.isPaused(this)) {
                refreshServiceStatus()
            } else if (ruleListState.filter == RuleFilter.BLOCKED_NOW) {
                refreshContactList(keepVisibleExpanded = true)
            }
        }
        binding.rvContacts.layoutManager = LinearLayoutManager(this)
        binding.rvContacts.addItemDecoration(DividerItemDecoration(this, DividerItemDecoration.VERTICAL))
        binding.rvContacts.adapter = adapter
    }

    private fun showRenameContact(name: String) {
        showRuleNameDialog(R.string.rename_rule_title, R.string.btn_save_rule_name, initialName = name) { newName ->
            when (BlockedContactsRepository.renameContact(this, name, newName)) {
                RenameResult.EMPTY_NAME -> R.string.error_empty_name
                RenameResult.NAME_TOO_LONG -> R.string.error_rename_name_too_long
                RenameResult.DUPLICATE_NAME -> R.string.error_duplicate_rule_name
                RenameResult.SUCCESS, RenameResult.RULE_NOT_FOUND -> null
            }
        }
    }

    private fun showDuplicateContact(name: String) {
        showRuleNameDialog(R.string.duplicate_rule_title, R.string.btn_duplicate_rule) { newName ->
            when (BlockedContactsRepository.duplicateContact(this, name, newName)) {
                DuplicateResult.EMPTY_NAME -> R.string.error_empty_name
                DuplicateResult.NAME_TOO_LONG -> R.string.error_rename_name_too_long
                DuplicateResult.DUPLICATE_NAME -> R.string.error_duplicate_rule_name
                DuplicateResult.SUCCESS, DuplicateResult.RULE_NOT_FOUND -> null
            }
        }
    }

    private fun showRuleNameDialog(
        @StringRes title: Int,
        @StringRes positiveLabel: Int,
        initialName: String? = null,
        saveRule: (String) -> Int?
    ) {
        val input = DialogRenameRuleBinding.inflate(layoutInflater)
        input.etRenameContact.setText(initialName)
        input.etRenameContact.doOnTextChanged { _, _, _, _ -> input.root.error = null }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(input.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(positiveLabel, null)
            .show()
        val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        save.setOnClickListener {
            val error = saveRule(input.etRenameContact.text?.toString().orEmpty())
            if (error == null) {
                dialog.dismiss()
                refreshContactList()
            } else {
                input.root.error = getString(error)
            }
        }
        input.etRenameContact.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { save.performClick(); true } else false
        }
    }

    private fun confirmDeleteContact(name: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_rule_title)
            .setMessage(getString(R.string.delete_rule_message, name))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.btn_delete_rule) { _, _ ->
                BlockedContactsRepository.removeContact(this, name)
                refreshContactList()
            }.show()
    }

    private fun setupListeners() {
        binding.btnOpenSettings.setOnClickListener {
            if (ConsentStore.hasConsent(this)) openAccessibilitySettings() else showConsentDisclosure()
        }
        binding.btnTimedPause.setOnClickListener { showTimedPauseOptions() }
        binding.btnPrivacy.setOnClickListener { startActivity(Intent(this, PrivacyActivity::class.java)) }
        binding.btnRevoke.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.revoke_title)
                .setMessage(R.string.revoke_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.btn_revoke) { _, _ ->
                    ConsentStore.revoke(this)
                    refreshServiceStatus()
                    Snackbar.make(binding.root, R.string.consent_revoked, Snackbar.LENGTH_LONG).show()
                }.show()
        }
        binding.btnDeleteData.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_data_title)
                .setMessage(R.string.delete_data_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.btn_delete_data) { _, _ ->
                    ConsentStore.revoke(this)
                    BlockedContactsRepository.clearAll(this)
                    binding.etContactName.text?.clear()
                    binding.etRuleSearch.text?.clear()
                    refreshContactList()
                    refreshServiceStatus()
                    Snackbar.make(binding.root, R.string.data_deleted, Snackbar.LENGTH_LONG).show()
                }.show()
        }
        binding.btnAdd.setOnClickListener { addContact() }
        binding.etContactName.doOnTextChanged { _, _, _, _ -> binding.contactNameInput.error = null }
        binding.etContactName.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { addContact(); true } else false
        }
        binding.etRuleSearch.doOnTextChanged { _, _, _, _ -> refreshContactList() }
        binding.ruleStatusFilter.check(when (ruleListState.filter) {
            RuleFilter.ALL -> R.id.filterAllRules
            RuleFilter.ENABLED -> R.id.filterEnabledRules
            RuleFilter.DISABLED -> R.id.filterDisabledRules
            RuleFilter.BLOCKED_NOW -> R.id.filterBlockedNowRules
        })
        binding.ruleStatusFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            ruleListState.filter = when (checkedIds.singleOrNull()) {
                R.id.filterEnabledRules -> RuleFilter.ENABLED
                R.id.filterDisabledRules -> RuleFilter.DISABLED
                R.id.filterBlockedNowRules -> RuleFilter.BLOCKED_NOW
                else -> RuleFilter.ALL
            }
            refreshContactList()
        }
    }

    private fun showTimedPauseOptions() {
        val options = arrayOf(getString(R.string.pause_15_minutes), getString(R.string.pause_1_hour))
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.pause_temporarily)
            .setItems(options) { _, choice ->
                ConsentStore.pauseFor(this, TimeUnit.MINUTES.toMillis(if (choice == 0) 15 else 60))
                refreshServiceStatus()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showConsentDisclosure() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.disclosure_title)
            .setMessage(R.string.disclosure_message)
            .setNegativeButton(R.string.disclosure_reject) { _, _ ->
                ConsentStore.revoke(this)
                refreshServiceStatus()
            }
            .setPositiveButton(R.string.disclosure_accept) { _, _ ->
                ConsentStore.grant(this)
                refreshServiceStatus()
                openAccessibilitySettings()
            }.show()
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun addContact() {
        val name = binding.etContactName.text?.toString().orEmpty()
        when (BlockedContactsRepository.addContactWithResult(this, name)) {
            AddResult.EMPTY_NAME -> binding.contactNameInput.error = getString(R.string.error_empty_name)
            AddResult.NAME_TOO_LONG -> binding.contactNameInput.error = getString(R.string.error_rename_name_too_long)
            AddResult.DUPLICATE_NAME -> binding.contactNameInput.error = getString(R.string.error_duplicate_rule_name)
            AddResult.SUCCESS -> {
                binding.etContactName.text?.clear()
                refreshContactList()
            }
        }
    }

    private fun refreshContactList(
        keepVisibleExpanded: Boolean = false,
        forceEvaluateContact: String? = null
    ) {
        val query = binding.etRuleSearch.text?.toString()?.trim().orEmpty().withoutAccents()
        val filter = ruleListState.filter
        val savedContacts = BlockedContactsRepository.getBlockedContacts(this)
        ruleListState.expandedContacts.retainAll(savedContacts)
        val now = System.currentTimeMillis()
        val globalPaused = ConsentStore.hasConsent(this) && ConsentStore.isPaused(this, now)
        val visibleContacts = if (keepVisibleExpanded) {
            adapter.currentList.mapTo(mutableSetOf()) { it.name }
        } else {
            emptySet()
        }
        val contacts = savedContacts
            .filter { contact ->
                (query.isEmpty() || contact.withoutAccents().contains(query, ignoreCase = true)) &&
                    when (filter) {
                        RuleFilter.ALL -> true
                        RuleFilter.ENABLED -> BlockedContactsRepository.isContactBlockingEnabled(this, contact)
                        RuleFilter.DISABLED -> !BlockedContactsRepository.isContactBlockingEnabled(this, contact)
                        RuleFilter.BLOCKED_NOW -> !globalPaused && (
                            BlockedContactsRepository.isContactBlockedNow(this, contact) ||
                                (keepVisibleExpanded &&
                                    contact != forceEvaluateContact &&
                                    contact in ruleListState.expandedContacts &&
                                    contact in visibleContacts)
                        )
                    }
            }
            .map { ContactListAdapter.ContactItem(name = it) }
        adapter.submitSortedList(contacts)
        binding.tvEmpty.setText(when {
            savedContacts.isEmpty() -> R.string.no_contacts
            filter == RuleFilter.BLOCKED_NOW && query.isEmpty() -> R.string.no_blocked_now_rules
            filter != RuleFilter.ALL -> R.string.no_matching_filtered_rules
            else -> R.string.no_matching_rules
        })
        binding.tvEmpty.visibility = if (contacts.isEmpty()) View.VISIBLE else View.GONE
        binding.rvContacts.visibility = if (contacts.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun refreshServiceStatus() {
        binding.root.removeCallbacks(refreshAfterPause)
        val consent = ConsentStore.hasConsent(this)
        val enabled = isAccessibilityServiceEnabled()
        val now = System.currentTimeMillis()
        val paused = ConsentStore.isPaused(this, now)
        val timedPauseUntil = ConsentStore.pauseUntil(this)?.takeIf { consent && it > now }
        val status = when {
            !consent -> R.string.service_status_no_consent
            !enabled -> R.string.service_status_inactive
            paused -> R.string.service_status_paused
            else -> R.string.service_status_active
        }
        binding.tvServiceStatus.setText(status)
        binding.tvServiceStatus.setBackgroundColor(
            if (consent && enabled && !paused) 0xFF283593.toInt() else 0xFF455A64.toInt()
        )
        // Do not let this programmatic update overwrite the stored pause preference.
        binding.switchPause.setOnCheckedChangeListener(null)
        binding.switchPause.isChecked = paused
        binding.switchPause.isEnabled = consent
        binding.switchPause.setOnCheckedChangeListener { _, checked ->
            ConsentStore.setPaused(this, checked)
            refreshServiceStatus()
        }
        binding.btnTimedPause.isVisible = consent && !paused
        binding.tvPauseUntil.isVisible = timedPauseUntil != null
        if (timedPauseUntil != null) {
            val endTime = DateFormat.getTimeFormat(this).format(Date(timedPauseUntil))
            binding.tvPauseUntil.text = getString(R.string.pause_until, endTime)
            binding.root.postDelayed(refreshAfterPause, timedPauseUntil - now)
        }
        binding.btnRevoke.isEnabled = consent || enabled
        adapter.refreshRuleSummaries()
        if (ruleListState.filter == RuleFilter.BLOCKED_NOW) refreshContactList()
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expected = ComponentName(this, BlockerAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabledServices.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }
}
