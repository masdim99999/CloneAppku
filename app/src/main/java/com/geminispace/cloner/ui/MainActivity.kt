package com.geminispace.cloner.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.PopupMenu
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.geminispace.cloner.data.GeminiSlot
import com.geminispace.cloner.data.SlotRepository
import com.geminispace.cloner.databinding.ActivityMainBinding
import com.geminispace.cloner.databinding.DialogEditSlotBinding
import com.geminispace.cloner.util.BiometricLockHelper
import com.geminispace.cloner.util.ProcessManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repo: SlotRepository
    private lateinit var adapter: SlotAdapter
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isUnlocked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        repo = SlotRepository(this)
        setupUi()
        checkGlobalLockThenProceed(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isUnlocked) {
            handleShortcutLaunch(intent)
        } else {
            checkGlobalLockThenProceed(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        if (isUnlocked) {
            refreshDashboard()
        }
    }

    private fun setupUi() {
        adapter = SlotAdapter(
            onOpenClick = { slot -> openSlotWithLockCheck(slot) },
            onFreezeClick = { slot ->
                ProcessManager.freezeSlot(this, slot.id)
                Toast.makeText(this, "Membekukan ${slot.name}...", Toast.LENGTH_SHORT).show()
                mainHandler.postDelayed({ refreshDashboard() }, 500)
            },
            onMoreClick = { slot, anchor -> showSlotMenu(slot, anchor) }
        )

        binding.rvSlots.layoutManager = LinearLayoutManager(this)
        binding.rvSlots.adapter = adapter

        binding.fabAddSlot.setOnClickListener {
            val nextId = repo.getNextAvailableSlotId()
            if (nextId == null) {
                Toast.makeText(
                    this,
                    "Maksimal ${SlotRepository.MAX_SLOTS} slot tercapai",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                showEditSlotDialog(
                    existing = null,
                    newSlotId = nextId
                )
            }
        }

        binding.btnFreezeAll.setOnClickListener {
            ProcessManager.freezeAllSlots(this)
            Toast.makeText(this, "Semua slot dibekukan", Toast.LENGTH_SHORT).show()
            mainHandler.postDelayed({ refreshDashboard() }, 500)
        }

        binding.btnGlobalLock.setOnClickListener {
            val newState = !repo.isGlobalAppLockEnabled
            if (newState && !BiometricLockHelper.canAuthenticate(this)) {
                Toast.makeText(
                    this,
                    "Aktifkan PIN/Sidik Jari di pengaturan HP terlebih dulu",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }
            repo.isGlobalAppLockEnabled = newState
            updateGlobalLockButton()
            Toast.makeText(
                this,
                if (newState) "Kunci Aplikasi Global AKTIF" else "Kunci Aplikasi Global NONAKTIF",
                Toast.LENGTH_SHORT
            ).show()
        }

        updateGlobalLockButton()
    }

    private fun checkGlobalLockThenProceed(launchIntent: Intent?) {
        if (!repo.isGlobalAppLockEnabled || isUnlocked) {
            isUnlocked = true
            refreshDashboard()
            handleShortcutLaunch(launchIntent)
            return
        }

        BiometricLockHelper.authenticate(
            activity = this,
            title = "Buka GeminiSpace",
            subtitle = "Verifikasi untuk mengakses ruang akun Gemini",
            onSuccess = {
                isUnlocked = true
                refreshDashboard()
                handleShortcutLaunch(launchIntent)
            },
            onFailureOrCancel = {
                finish()
            }
        )
    }

    private fun handleShortcutLaunch(launchIntent: Intent?) {
        val targetId = launchIntent?.getIntExtra(ProcessManager.EXTRA_LAUNCH_SLOT_ID, -1) ?: -1
        if (targetId != -1) {
            launchIntent?.removeExtra(ProcessManager.EXTRA_LAUNCH_SLOT_ID)
            val slot = repo.getSlots().firstOrNull { it.id == targetId }
            if (slot != null) {
                openSlotWithLockCheck(slot)
            }
        }
    }

    private fun openSlotWithLockCheck(slot: GeminiSlot) {
        if (slot.requireLock) {
            BiometricLockHelper.authenticate(
                activity = this,
                title = "Buka ${slot.name}",
                subtitle = "Slot ini dilindungi kunci keamanan",
                onSuccess = { ProcessManager.launchSlot(this, slot) },
                onFailureOrCancel = { }
            )
        } else {
            ProcessManager.launchSlot(this, slot)
        }
    }

    private fun refreshDashboard() {
        val slots = repo.getSlots()
        val runningIds = ProcessManager.getRunningSlotIds(this)
        adapter.submitData(slots, runningIds)

        binding.tvSummary.text = "Slot aktif di RAM: ${runningIds.size} dari ${slots.size}"
        binding.tvEmpty.visibility = if (slots.isEmpty()) View.VISIBLE else View.GONE
        updateGlobalLockButton()
    }

    private fun updateGlobalLockButton() {
        binding.btnGlobalLock.text =
            if (repo.isGlobalAppLockEnabled) "Kunci App: ON" else "Kunci App: OFF"
    }

    private fun showSlotMenu(slot: GeminiSlot, anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, "Edit Nama & Auto-Freeze")
            menu.add(0, 2, 1, "Buat Shortcut di Layar Utama")
            menu.add(0, 3, 2, "Hapus Cache Slot")
            menu.add(0, 4, 3, "Reset Akun (Logout Paksa)")
            menu.add(0, 5, 4, "Hapus Slot")

            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> showEditSlotDialog(existing = slot, newSlotId = slot.id)
                    2 -> {
                        val ok = ProcessManager.pinSlotShortcut(this@MainActivity, slot)
                        Toast.makeText(
                            this@MainActivity,
                            if (ok) "Permintaan shortcut dikirim" else "Launcher tidak mendukung shortcut",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    3 -> {
                        ProcessManager.clearSlotCache(this@MainActivity, slot.id)
                        Toast.makeText(
                            this@MainActivity,
                            "Cache ${slot.name} dibersihkan",
                            Toast.LENGTH_SHORT
                        ).show()
                        mainHandler.postDelayed({ refreshDashboard() }, 500)
                    }
                    4 -> confirmAction(
                        title = "Reset ${slot.name}?",
                        message = "Semua sesi login Google & cookie di slot ini akan dihapus."
                    ) {
                        ProcessManager.resetSlotAccount(this@MainActivity, slot.id)
                        Toast.makeText(this@MainActivity, "Akun direset", Toast.LENGTH_SHORT).show()
                        mainHandler.postDelayed({ refreshDashboard() }, 500)
                    }
                    5 -> confirmAction(
                        title = "Hapus ${slot.name}?",
                        message = "Slot beserta seluruh data login di dalamnya akan dihapus."
                    ) {
                        ProcessManager.resetSlotAccount(this@MainActivity, slot.id)
                        val list = repo.getSlots().filterNot { it.id == slot.id }
                        repo.saveSlots(list)
                        mainHandler.postDelayed({ refreshDashboard() }, 400)
                    }
                }
                true
            }
            show()
        }
    }

    private fun showEditSlotDialog(existing: GeminiSlot?, newSlotId: Int) {
        val dialogBinding = DialogEditSlotBinding.inflate(layoutInflater)
        dialogBinding.etSlotName.setText(existing?.name ?: "Gemini Akun $newSlotId")
        dialogBinding.swAutoFreeze.isChecked = existing?.autoFreeze ?: true
        dialogBinding.swSlotLock.isChecked = existing?.requireLock ?: false
        dialogBinding.etFreezeDelay.setText((existing?.freezeDelaySec ?: 15).toString())

        MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) "Tambah Slot #$newSlotId" else "Edit Slot #${existing.id}")
            .setView(dialogBinding.root)
            .setPositiveButton("Simpan") { _, _ ->
                val name = dialogBinding.etSlotName.text?.toString()?.trim().orEmpty()
                    .ifEmpty { "Gemini Akun $newSlotId" }
                val delay = dialogBinding.etFreezeDelay.text?.toString()?.toIntOrNull()
                    ?.coerceIn(5, 600) ?: 15
                val updated = GeminiSlot(
                    id = existing?.id ?: newSlotId,
                    name = name,
                    autoFreeze = dialogBinding.swAutoFreeze.isChecked,
                    freezeDelaySec = delay,
                    requireLock = dialogBinding.swSlotLock.isChecked
                )
                val list = repo.getSlots()
                val idx = list.indexOfFirst { it.id == updated.id }
                if (idx >= 0) list[idx] = updated else list.add(updated)
                repo.saveSlots(list)
                refreshDashboard()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun confirmAction(title: String, message: String, onConfirm: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Ya") { _, _ -> onConfirm() }
            .setNegativeButton("Batal", null)
            .show()
    }
}
