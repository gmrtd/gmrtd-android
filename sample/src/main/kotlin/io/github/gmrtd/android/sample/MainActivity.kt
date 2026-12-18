package io.github.gmrtd.android.sample

import android.app.Activity
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import io.github.gmrtd.android.CscaCertPool
import io.github.gmrtd.android.DocumentSummary
import io.github.gmrtd.android.ImageFormat
import io.github.gmrtd.android.MrtdCredential
import io.github.gmrtd.android.MrtdReadException
import io.github.gmrtd.android.MrtdReadOptions
import io.github.gmrtd.android.MrtdReader
import io.github.gmrtd.android.SampleDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reads a document with the details typed in, and shows the result. */
class MainActivity : Activity() {
    private val scope = MainScope()
    private val reader = MrtdReader()
    private var readJob: Job? = null

    private lateinit var documentNumber: EditText
    private lateinit var dateOfBirth: EditText
    private lateinit var dateOfExpiry: EditText
    private lateinit var can: EditText
    private lateinit var status: TextView
    private lateinit var face: ImageView
    private lateinit var details: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        documentNumber = findViewById(R.id.document_number)
        dateOfBirth = findViewById(R.id.date_of_birth)
        dateOfExpiry = findViewById(R.id.date_of_expiry)
        can = findViewById(R.id.can)
        status = findViewById(R.id.status)
        face = findViewById(R.id.face)
        details = findViewById(R.id.details)

        findViewById<Button>(R.id.read).setOnClickListener { read() }
        findViewById<Button>(R.id.cancel).setOnClickListener { readJob?.cancel() }
        findViewById<Button>(R.id.sample_document).setOnClickListener { showSampleDocument() }

        // Loading the trust anchors now keeps that cost out of the first read.
        scope.launch(Dispatchers.Default) {
            try {
                CscaCertPool.preload()
            } catch (e: Exception) {
                // The first read loads them again and reports the error itself.
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun credential(): MrtdCredential? {
        val canText = can.text.toString().trim()
        if (canText.isNotEmpty()) return MrtdCredential.Can(canText)
        val number = documentNumber.text.toString().trim()
        val birth = dateOfBirth.text.toString().trim()
        val expiry = dateOfExpiry.text.toString().trim()
        if (number.isEmpty() || birth.length != 6 || expiry.length != 6) return null
        return MrtdCredential.Mrzi(number, birth, expiry)
    }

    private fun read() {
        val credential = credential() ?: run {
            status.setText(R.string.enter_credential)
            return
        }
        readJob?.cancel()
        clearResult()
        status.setText(R.string.hold_document)
        readJob = scope.launch {
            try {
                val result = reader.read(
                    activity = this@MainActivity,
                    credential = credential,
                    options = MrtdReadOptions(requireAuthenticDocument = true),
                    onChipConnected = { status.setText(R.string.chip_detected) },
                    onStatus = { status.text = it.displayMessage(this@MainActivity) },
                )
                show(result.summary)
            } catch (e: MrtdReadException.NotAuthentic) {
                status.text = getString(R.string.rejected)
                e.summary?.let(::show)
            } catch (e: MrtdReadException) {
                status.text = e.displayMessage(this@MainActivity)
                details.text = e.message
            } catch (e: CancellationException) {
                status.setText(R.string.cancelled)
                throw e
            }
        }
    }

    private fun showSampleDocument() {
        clearResult()
        scope.launch {
            val result = withContext(Dispatchers.Default) { SampleDocument.load() }
            status.text = getString(R.string.sample_document)
            show(result.summary)
        }
    }

    private fun clearResult() {
        face.setImageDrawable(null)
        details.text = ""
    }

    private fun show(summary: DocumentSummary) {
        val identity = summary.identityAttributes
        val photo = identity?.faceImages?.firstOrNull()
        val photoBytes = photo?.data
        if (photoBytes != null && photo.format == ImageFormat.Jpeg) {
            face.setImageBitmap(BitmapFactory.decodeByteArray(photoBytes, 0, photoBytes.size))
        }
        details.text = buildString {
            appendLine("Name: ${identity?.name?.primary.orEmpty()}, ${identity?.name?.secondary.orEmpty()}")
            appendLine("Document number: ${identity?.documentNumber.orEmpty()}")
            appendLine("Nationality: ${identity?.nationality?.name ?: identity?.nationality?.alpha3.orEmpty()}")
            appendLine("Date of birth: ${identity?.dateOfBirth.orEmpty()}")
            appendLine("Date of expiry: ${identity?.dateOfExpiry.orEmpty()} (expired: ${identity?.expired})")
            appendLine()
            appendLine("Data trusted: ${summary.dataTrusted}")
            appendLine("Chip authenticity: ${summary.chipAuthenticity}")
            appendLine("Passive authentication: ${summary.passiveAuth?.status} ${summary.passiveAuth?.error.orEmpty()}")
            summary.passiveAuth?.sod?.chain?.forEach { certificate ->
                appendLine("  ${certificate.role}: ${certificate.subject.orEmpty()}")
            }
            if (photo != null && photo.format != ImageFormat.Jpeg) {
                appendLine("Photo: ${photo.format} (not decoded: Android has no built-in JPEG 2000 decoder)")
            }
        }
    }
}
