package com.syncwave.app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.syncwave.app.R
import com.syncwave.app.databinding.FragmentProfileBinding
import com.syncwave.app.util.Constants
import java.util.concurrent.Executors

class ProfileFragment : Fragment(), RefreshableTab {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!
    private val dbExecutor = Executors.newSingleThreadExecutor()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val shell = requireActivity() as MainShellActivity
        val prefs = shell.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)

        binding.rowEditProfile.setOnClickListener {
            val input = EditText(requireContext()).apply {
                setText(prefs.getString(Constants.PREF_USER_NAME, getString(R.string.default_user_name)))
            }
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.edit_profile)
                .setView(input)
                .setPositiveButton("Save") { _, _ ->
                    val name = input.text.toString().trim().ifBlank { "Ajinkya" }
                    prefs.edit().putString(Constants.PREF_USER_NAME, name).apply()
                    refreshUi()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        binding.rowMeshSettings.setOnClickListener {
            val presets = arrayOf("Ultra-Low (35 ms)", "Balanced (50 ms)", "Stable (80 ms)")
            val values = intArrayOf(35, 50, 80)
            val current = prefs.getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
            val checkedIdx = values.indexOf(current).coerceAtLeast(1)

            AlertDialog.Builder(requireContext())
                .setTitle("Live Audio Jitter Buffer")
                .setSingleChoiceItems(presets, checkedIdx) { dlg, which ->
                    prefs.edit().putInt(Constants.PREF_JITTER_MS, values[which]).apply()
                    Toast.makeText(requireContext(), "Jitter set to ${values[which]} ms", Toast.LENGTH_SHORT).show()
                    dlg.dismiss()
                }
                .show()
        }

        binding.rowDeviceSettings.setOnClickListener {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }.onFailure {
                Toast.makeText(requireContext(), "Battery settings unavailable", Toast.LENGTH_SHORT).show()
            }
        }

        binding.rowNotifications.setOnClickListener {
            runCatching {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
                }
                startActivity(intent)
            }.onFailure {
                Toast.makeText(requireContext(), "Notification settings unavailable", Toast.LENGTH_SHORT).show()
            }
        }

        refreshUi()
    }

    override fun refreshUi() {
        val b = _binding ?: return
        val shell = activity as? MainShellActivity ?: return
        val prefs = shell.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val name = prefs.getString(Constants.PREF_USER_NAME, getString(R.string.default_user_name))
        val role = if (shell.app.meshManager.isHost) getString(R.string.role_anchor_host) else getString(R.string.role_member)
        b.tvProfileNameRole.text = "$name • $role"
        b.tvStatPeers.text = shell.latestPeers.size.toString()
        val rtt = shell.app.meshManager.clockSync.lastRttMs
        b.tvStatSyncMs.text = "${if (rtt > 0) rtt else 2}ms"

        dbExecutor.execute {
            val count = shell.app.sessionDao.getAllSessionsNewestFirst().size
            shell.runOnUiThread {
                _binding?.tvStatSessions?.text = count.toString()
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
