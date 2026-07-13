package com.example.smsexportapp

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Telephony
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.*

val GovBlue = Color(0xFF004EA2)
val GovRed = Color(0xFFE30613)

data class ExportMessage(
    val timestamp: Long,
    val typeStr: String,
    val address: String,
    val body: String,
    val attachments: String
)

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {

    private var selectedContactName by mutableStateOf("선택된 연락처 없음")
    private var selectedContactNumbers = listOf<String>()
    
    private var manualPhoneNumber by mutableStateOf("")

    private var startDate by mutableStateOf<Long?>(null)
    private var endDate by mutableStateOf<Long?>(null)

    private var isExporting by mutableStateOf(false)
    private var exportStatus by mutableStateOf("")

    private val pickContactLauncher = registerForActivityResult(ActivityResultContracts.PickContact()) { uri: Uri? ->
        uri?.let {
            val cursor = contentResolver.query(it, null, null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                val hasPhoneIndex = cursor.getColumnIndex(ContactsContract.Contacts.HAS_PHONE_NUMBER)
                val idIndex = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                val nameIndex = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                
                if (hasPhoneIndex != -1 && idIndex != -1 && nameIndex != -1) {
                    val hasPhone = cursor.getString(hasPhoneIndex)
                    val contactId = cursor.getString(idIndex)
                    selectedContactName = cursor.getString(nameIndex) ?: "알 수 없음"

                    if (hasPhone.equals("1", ignoreCase = true)) {
                        val phones = contentResolver.query(
                            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                            null,
                            ContactsContract.CommonDataKinds.Phone.CONTACT_ID + " = " + contactId,
                            null,
                            null
                        )
                        val numbers = mutableListOf<String>()
                        if (phones != null) {
                            val numberIndex = phones.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                            if (numberIndex != -1) {
                                while (phones.moveToNext()) {
                                    val num = phones.getString(numberIndex)
                                    val normalizedNum = num.replace("-", "").replace(" ", "")
                                    numbers.add(normalizedNum)
                                }
                            }
                            phones.close()
                        }
                        selectedContactNumbers = numbers
                    } else {
                        selectedContactNumbers = emptyList()
                    }
                }
                cursor.close()
            }
        }
    }

    private val openDocumentTreeLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        uri?.let {
            exportMessagesToFolder(it)
        } ?: run {
            exportStatus = "저장 폴더 선택 취소됨"
            isExporting = false
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        val smsGranted = permissions[Manifest.permission.READ_SMS] ?: false
        val contactsGranted = permissions[Manifest.permission.READ_CONTACTS] ?: false
        if (smsGranted && contactsGranted) {
            Toast.makeText(this, "권한이 허용되었습니다.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "SMS 및 주소록 권한이 필요합니다.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = GovBlue,
                    onPrimary = Color.White,
                    secondary = GovRed,
                    onSecondary = Color.White,
                    surface = Color(0xFFF8F9FA),
                    background = Color.White
                )
            ) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("MMS/SMS추출기", fontWeight = FontWeight.Bold, color = Color.White) },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = GovBlue)
                        )
                    },
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .padding(innerPadding)
                            .padding(horizontal = 24.dp)
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Spacer(modifier = Modifier.height(8.dp))
                        
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .padding(20.dp)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Text("연락처 대상 설정", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = GovBlue)
                                
                                OutlinedTextField(
                                    value = manualPhoneNumber,
                                    onValueChange = { manualPhoneNumber = it },
                                    label = { Text("전화번호 직접 입력 (예: 01012345678)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("또는 주소록에서 선택:", style = MaterialTheme.typography.bodyMedium)
                                    Button(
                                        onClick = { checkPermissionsAndRun { pickContactLauncher.launch(null) } },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE0E0E0), contentColor = Color.Black)
                                    ) {
                                        Text("주소록 열기")
                                    }
                                }

                                if (selectedContactName != "선택된 연락처 없음") {
                                    Surface(
                                        color = Color(0xFFF0F4F8),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text("선택된 연락처: $selectedContactName", fontWeight = FontWeight.SemiBold)
                                            Text("등록된 번호: ${selectedContactNumbers.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                                        }
                                    }
                                }
                            }
                        }

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .padding(20.dp)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Text("조회 기간 설정", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = GovBlue)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("시작일", style = MaterialTheme.typography.labelMedium, color = Color.Gray)
                                        Text(formatDate(startDate), fontWeight = FontWeight.SemiBold)
                                    }
                                    
                                    val datePickerStateStart = rememberDatePickerState()
                                    var showStartPicker by remember { mutableStateOf(false) }
                                    
                                    Button(onClick = { showStartPicker = true }, colors = ButtonDefaults.buttonColors(containerColor = GovBlue)) {
                                        Text("선택")
                                    }
                                    
                                    if (showStartPicker) {
                                        DatePickerDialog(
                                            onDismissRequest = { showStartPicker = false },
                                            confirmButton = {
                                                TextButton(onClick = {
                                                    startDate = datePickerStateStart.selectedDateMillis
                                                    showStartPicker = false
                                                }) { Text("확인") }
                                            }
                                        ) {
                                            DatePicker(state = datePickerStateStart)
                                        }
                                    }
                                }

                                HorizontalDivider(color = Color(0xFFEEEEEE))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("종료일", style = MaterialTheme.typography.labelMedium, color = Color.Gray)
                                        Text(formatDate(endDate), fontWeight = FontWeight.SemiBold)
                                    }
                                    
                                    val datePickerStateEnd = rememberDatePickerState()
                                    var showEndPicker by remember { mutableStateOf(false) }
                                    
                                    Button(onClick = { showEndPicker = true }, colors = ButtonDefaults.buttonColors(containerColor = GovBlue)) {
                                        Text("선택")
                                    }
                                    
                                    if (showEndPicker) {
                                        DatePickerDialog(
                                            onDismissRequest = { showEndPicker = false },
                                            confirmButton = {
                                                TextButton(onClick = {
                                                    endDate = datePickerStateEnd.selectedDateMillis
                                                    endDate = endDate?.plus(86399999L) 
                                                    showEndPicker = false
                                                }) { Text("확인") }
                                            }
                                        ) {
                                            DatePicker(state = datePickerStateEnd)
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            onClick = {
                                val hasInput = manualPhoneNumber.isNotBlank() || selectedContactNumbers.isNotEmpty()
                                if (!hasInput) {
                                    Toast.makeText(this@MainActivity, "전화번호를 입력하거나 주소록에서 선택해주세요.", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                checkPermissionsAndRun {
                                    isExporting = true
                                    exportStatus = "저장할 위치(폴더)를 선택해 주세요..."
                                    openDocumentTreeLauncher.launch(null)
                                }
                            },
                            enabled = !isExporting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = GovBlue)
                        ) {
                            Text(if (isExporting) "추출 중..." else "메시지 및 첨부파일 추출 (폴더 선택)", fontSize = MaterialTheme.typography.titleMedium.fontSize, fontWeight = FontWeight.Bold)
                        }

                        if (exportStatus.isNotEmpty()) {
                            Text(
                                text = exportStatus,
                                color = if (exportStatus.contains("오류") || exportStatus.contains("취소")) GovRed else GovBlue,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                        
                        Spacer(modifier = Modifier.height(32.dp))
                    }
                }
            }
        }

        checkPermissionsAndRun {}
    }

    private fun checkPermissionsAndRun(action: () -> Unit) {
        val hasSms = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
        val hasContacts = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        
        if (hasSms && hasContacts) {
            action()
        } else {
            requestPermissionLauncher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.READ_CONTACTS))
        }
    }

    private fun formatDate(millis: Long?): String {
        if (millis == null) return "선택 안됨"
        return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(millis))
    }

    private fun isNumberMatch(rawAddress: String, targetNumbers: List<String>): Boolean {
        val normAddress = rawAddress.replace("-", "").replace(" ", "").replace("+82", "0")
        return targetNumbers.any {
            val normSelected = it.replace("+82", "0")
            if (normSelected.length >= 8) {
                normAddress.endsWith(normSelected.takeLast(8))
            } else {
                normAddress == normSelected
            }
        }
    }

    private fun cleanBody(rawBody: String): String {
        val bodyClean = rawBody.replace(Regex("[\\s\\p{Z}]+"), " ").trim()
        return bodyClean.replace("\"", "\"\"")
    }

    private fun exportMessagesToFolder(treeUri: Uri) {
        exportStatus = "데이터 분석 및 파일 복사 중..."
        val contentResolver = this.contentResolver

        Thread {
            try {
                val dir = DocumentFile.fromTreeUri(this, treeUri)
                if (dir == null || !dir.isDirectory || !dir.canWrite()) {
                    throw Exception("선택한 폴더에 접근하거나 쓸 수 없습니다.")
                }

                val targetNumbers = mutableListOf<String>()
                targetNumbers.addAll(selectedContactNumbers)
                if (manualPhoneNumber.isNotBlank()) {
                    targetNumbers.add(manualPhoneNumber.replace("-", "").replace(" ", ""))
                }

                val smsList = extractSms(targetNumbers)
                val mmsList = extractMms(dir, targetNumbers)

                val combined = (smsList + mmsList).sortedBy { it.timestamp }

                val fileName = "Exported_Messages_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())}.csv"
                val csvFile = dir.createFile("text/csv", fileName)
                
                if (csvFile == null) {
                    throw Exception("CSV 파일을 생성할 수 없습니다.")
                }

                contentResolver.openOutputStream(csvFile.uri)?.use { outputStream ->
                    OutputStreamWriter(outputStream, "UTF-8").use { writer ->
                        writer.write("\uFEFF")
                        writer.write("Date,Type,Phone,Message,Attachments\n")

                        for (msg in combined) {
                            val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(msg.timestamp))
                            writer.write("\"$dateStr\",\"${msg.typeStr}\",\"${msg.address}\",\"${msg.body}\",\"${msg.attachments}\"\n")
                        }
                    }
                }

                runOnUiThread {
                    exportStatus = "완료! SMS ${smsList.size}건, MMS ${mmsList.size}건 저장 성공."
                    isExporting = false
                }
            } catch (e: Exception) {
                runOnUiThread {
                    exportStatus = "오류 발생: ${e.message}"
                    isExporting = false
                }
                Log.e("SmsExportApp", "Export failed", e)
            }
        }.start()
    }

    private fun extractSms(targetNumbers: List<String>): List<ExportMessage> {
        val results = mutableListOf<ExportMessage>()
        
        val selection = java.lang.StringBuilder()
        val selectionArgs = mutableListOf<String>()

        if (startDate != null) {
            selection.append("${Telephony.Sms.DATE} >= ?")
            selectionArgs.add(startDate.toString())
        }
        if (endDate != null) {
            if (selection.isNotEmpty()) selection.append(" AND ")
            selection.append("${Telephony.Sms.DATE} <= ?")
            selectionArgs.add(endDate.toString())
        }

        val cursor = contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.DATE, Telephony.Sms.BODY, Telephony.Sms.TYPE),
            selection.toString().takeIf { it.isNotEmpty() },
            selectionArgs.toTypedArray().takeIf { it.isNotEmpty() },
            null
        )

        cursor?.use {
            val addressIndex = it.getColumnIndex(Telephony.Sms.ADDRESS)
            val dateIndex = it.getColumnIndex(Telephony.Sms.DATE)
            val bodyIndex = it.getColumnIndex(Telephony.Sms.BODY)
            val typeIndex = it.getColumnIndex(Telephony.Sms.TYPE)

            while (it.moveToNext()) {
                val address = it.getString(addressIndex) ?: ""
                
                if (isNumberMatch(address, targetNumbers)) {
                    val dateMillis = it.getLong(dateIndex)
                    val bodyRaw = it.getString(bodyIndex) ?: ""
                    val body = cleanBody(bodyRaw)
                    val typeInt = it.getInt(typeIndex)
                    val typeStr = if (typeInt == Telephony.Sms.MESSAGE_TYPE_SENT) "Sent" else "Received"

                    results.add(ExportMessage(dateMillis, typeStr, address, body, ""))
                }
            }
        }
        return results
    }

    private fun extractMms(dir: DocumentFile, targetNumbers: List<String>): List<ExportMessage> {
        val results = mutableListOf<ExportMessage>()
        
        val selection = java.lang.StringBuilder()
        val selectionArgs = mutableListOf<String>()

        // MMS date is in seconds
        if (startDate != null) {
            selection.append("date >= ?")
            selectionArgs.add((startDate!! / 1000).toString())
        }
        if (endDate != null) {
            if (selection.isNotEmpty()) selection.append(" AND ")
            selection.append("date <= ?")
            selectionArgs.add((endDate!! / 1000).toString())
        }

        val cursor = contentResolver.query(
            Uri.parse("content://mms"),
            arrayOf("_id", "date", "msg_box"),
            selection.toString().takeIf { it.isNotEmpty() },
            selectionArgs.toTypedArray().takeIf { it.isNotEmpty() },
            null
        )

        cursor?.use {
            val idIndex = it.getColumnIndex("_id")
            val dateIndex = it.getColumnIndex("date")
            val msgBoxIndex = it.getColumnIndex("msg_box")

            while (it.moveToNext()) {
                val mmsId = it.getString(idIndex)
                var dateMillis = it.getLong(dateIndex)
                if (dateMillis < 10000000000L) dateMillis *= 1000 // Convert seconds to millis if needed
                val msgBox = it.getInt(msgBoxIndex)
                val typeStr = if (msgBox == 2) "Sent" else "Received"

                // Extract address
                val addressList = getMmsAddresses(mmsId, msgBox)
                val matchingAddress = addressList.firstOrNull { addr -> isNumberMatch(addr, targetNumbers) }

                if (matchingAddress != null) {
                    // Extract parts
                    val (body, attachments) = getMmsParts(mmsId, dir)
                    results.add(ExportMessage(dateMillis, typeStr, matchingAddress, cleanBody(body), attachments.joinToString(", ")))
                }
            }
        }
        return results
    }

    private fun getMmsAddresses(mmsId: String, msgBox: Int): List<String> {
        val addresses = mutableListOf<String>()
        val uri = Uri.parse("content://mms/$mmsId/addr")
        val cursor = contentResolver.query(uri, arrayOf("address", "type"), null, null, null)
        
        cursor?.use {
            val addrIndex = it.getColumnIndex("address")
            val typeIndex = it.getColumnIndex("type")
            while (it.moveToNext()) {
                val addr = it.getString(addrIndex)
                val type = it.getInt(typeIndex)
                // 137 is FROM, 151 is TO
                if (addr != "insert-address-token" && addr != "PduHeaders.FROM_INSERT_ADDRESS_TOKEN_STR") {
                    if (msgBox == 1 && type == 137) { // Inbox -> Sender
                        addresses.add(addr)
                    } else if (msgBox == 2 && type == 151) { // Sent -> Receiver
                        addresses.add(addr)
                    }
                }
            }
        }
        return addresses
    }

    private fun getMmsParts(mmsId: String, dir: DocumentFile): Pair<String, List<String>> {
        var body = ""
        val attachments = mutableListOf<String>()
        
        val uri = Uri.parse("content://mms/part")
        val cursor = contentResolver.query(uri, arrayOf("_id", "ct", "name", "text", "cl"), "mid = ?", arrayOf(mmsId), null)
        
        cursor?.use {
            val idIndex = it.getColumnIndex("_id")
            val ctIndex = it.getColumnIndex("ct")
            val nameIndex = it.getColumnIndex("name")
            val textIndex = it.getColumnIndex("text")
            val clIndex = it.getColumnIndex("cl")

            while (it.moveToNext()) {
                val partId = it.getString(idIndex)
                val ct = it.getString(ctIndex)

                if ("text/plain" == ct) {
                    var data = it.getString(textIndex)
                    if (data == null) {
                        try {
                            val partUri = Uri.parse("content://mms/part/$partId")
                            contentResolver.openInputStream(partUri)?.bufferedReader()?.use { reader ->
                                data = reader.readText()
                            }
                        } catch (e: Exception) {
                            Log.e("SmsExportApp", "Failed to read text part", e)
                        }
                    }
                    if (data != null) {
                        body += data
                    }
                } else if (ct != null && (ct.startsWith("image/") || ct.startsWith("video/") || ct.startsWith("audio/"))) {
                    var fileName = it.getString(nameIndex)
                    if (fileName.isNullOrBlank()) fileName = it.getString(clIndex)
                    if (fileName.isNullOrBlank()) fileName = "media_$partId"
                    
                    // Sanitize file name
                    fileName = fileName.replace("[^a-zA-Z0-9.\\-_]".toRegex(), "_")
                    
                    try {
                        val partUri = Uri.parse("content://mms/part/$partId")
                        val ext = if (fileName.contains(".")) fileName.substringAfterLast(".") else ct.substringAfterLast("/")
                        val cleanName = if (fileName.contains(".")) fileName.substringBeforeLast(".") else fileName
                        val finalName = "${cleanName}_${partId}.${ext}"

                        val newFile = dir.createFile(ct, finalName)
                        if (newFile != null) {
                            contentResolver.openInputStream(partUri)?.use { input ->
                                contentResolver.openOutputStream(newFile.uri)?.use { output ->
                                    input.copyTo(output)
                                }
                            }
                            attachments.add(finalName)
                        }
                    } catch (e: Exception) {
                        Log.e("SmsExportApp", "Failed to copy media part", e)
                    }
                }
            }
        }
        return Pair(body, attachments)
    }
}
