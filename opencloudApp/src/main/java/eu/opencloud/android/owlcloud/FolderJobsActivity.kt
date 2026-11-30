// SPDX-License-Identifier: GPL-2.0-only
package eu.opencloud.android.owlcloud

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.SharedPreferences
import android.view.MenuItem
import android.view.Menu
import android.widget.ProgressBar
import androidx.core.content.ContextCompat
import androidx.appcompat.app.AlertDialog
import eu.opencloud.android.ui.activity.FileActivity
import eu.opencloud.android.R

/** Uses the existing authenticated activity base, including the application's lock screen. */
class FolderJobsActivity : FileActivity() {
    private lateinit var content: LinearLayout
    private lateinit var jobs: FolderJobs
    private lateinit var section: LinearLayout
    private val statusListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        runOnUiThread { if (::content.isInitialized) render() }
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private val selected = arrayListOf<String>()
    private var pairing = false
    private val accountName get() = intent.getStringExtra("folder.account") ?: ""
    private val remote get() = intent.getStringExtra("folder.remote") ?: "/"
    private val space get() = intent.getStringExtra("folder.space")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (accountName.isEmpty()) { finish(); return }
        jobs = FolderJobs(this)
        selected.addAll(savedInstanceState?.getStringArrayList("selected") ?: emptyList())
        pairing = savedInstanceState?.getBoolean("pairing") ?: false
        title = getString(R.string.owlcloud_folder_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (16 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
        }
        setContentView(ScrollView(this).apply { addView(content) })
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putStringArrayList("selected", selected)
        outState.putBoolean("pairing", pairing)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        getSharedPreferences("owlcloud.folder.jobs", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(statusListener)
    }
    override fun onStop() {
        getSharedPreferences("owlcloud.folder.jobs", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(statusListener)
        super.onStop()
    }
    override fun onCreateOptionsMenu(menu: Menu): Boolean = false

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }
    private fun card(title: String) {
        section = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(ContextCompat.getColor(this@FolderJobsActivity, R.color.theme_color_surface))
                setStroke(dp(1), ContextCompat.getColor(this@FolderJobsActivity, R.color.theme_color_outline))
            }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) }
        }
        content.addView(section)
        section.addView(TextView(this).apply {
            text = title
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@FolderJobsActivity, R.color.theme_color_on_surface))
            setPadding(0, 0, 0, dp(10))
        })
    }
    private fun label(text: String) {
        section.addView(TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@FolderJobsActivity, R.color.theme_color_on_surface_variant))
            setPadding(0, 0, 0, dp(12))
        })
    }
    private fun button(text: String, action: () -> Unit) {
        section.addView(Button(this).apply {
            this.text = text
            isAllCaps = false
            minHeight = dp(48)
            setOnClickListener { action() }
        })
    }
    private fun render() {
        content.removeAllViews()
        card(getString(R.string.owlcloud_workspace_title))
        label(accountName)
        label(getString(R.string.owlcloud_destination, remote))
        card(getString(R.string.owlcloud_folder_upload))
        label(getString(R.string.owlcloud_folder_explanation))
        button(getString(R.string.owlcloud_add_folder)) { pick(false) }
        selected.forEach { uri ->
            button(getString(R.string.owlcloud_remove_selection, Uri.parse(uri).lastPathSegment)) { selected.remove(uri); render() }
        }
        if (selected.isNotEmpty()) button(getString(R.string.owlcloud_upload_selected, selected.size)) {
            try {
                val iterator = selected.iterator()
                while (iterator.hasNext()) {
                    jobs.add(accountName, space, remote, Uri.parse(iterator.next()), false)
                    iterator.remove()
                }
            } catch (error: Exception) { message(error.message ?: "Cannot schedule upload") }
            render()
        }
        card(getString(R.string.owlcloud_two_way))
        label(getString(R.string.owlcloud_sync_summary))
        button(getString(R.string.owlcloud_pair_folder)) {
            AlertDialog.Builder(this).setMessage(R.string.owlcloud_sync_explanation)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.owlcloud_select_folder) { _, _ -> pick(true) }.show()
        }
        val accountJobs = jobs.all().filter { it.account == accountName }
        card(getString(R.string.owlcloud_activity_title))
        if (accountJobs.isEmpty()) label(getString(R.string.owlcloud_no_jobs))
        button(getString(R.string.owlcloud_refresh_status)) { render() }
        accountJobs.forEach { job ->
            val status = jobs.status(job.id)
            card(if (job.sync) getString(R.string.owlcloud_two_way) else getString(R.string.owlcloud_folder_upload))
            label(getString(R.string.owlcloud_destination, job.remote))
            label(Uri.parse(job.tree).lastPathSegment ?: job.tree)
            label(status)
            if (status.startsWith("Running")) section.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                isIndeterminate = true
                contentDescription = getString(R.string.owlcloud_in_progress)
            })
            button(getString(R.string.owlcloud_stop_job)) {
                AlertDialog.Builder(this).setMessage(R.string.owlcloud_stop_explanation)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.owlcloud_stop_job) { _, _ -> jobs.remove(job); render() }.show()
            }
        }
    }
    private fun pick(sync: Boolean) {
        pairing = sync
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            if (sync) addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }, PICK_FOLDER)
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_FOLDER || resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val needed = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                (if (pairing) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            check(data.flags and needed == needed) { "The folder provider did not grant the required access." }
            contentResolver.takePersistableUriPermission(uri, needed)
            if (pairing) jobs.add(accountName, space, remote, uri, true)
            else if (!selected.contains(uri.toString())) selected.add(uri.toString())
        } catch (error: Exception) { message(error.message ?: "Cannot access this folder") }
        render()
    }
    private fun message(text: String) { Toast.makeText(this, text, Toast.LENGTH_LONG).show() }
    companion object { private const val PICK_FOLDER = 4102 }
}
