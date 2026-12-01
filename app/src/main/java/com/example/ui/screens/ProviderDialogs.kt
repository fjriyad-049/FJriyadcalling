package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.MinuteOffer
import com.example.data.model.UserAccount

@Composable
fun OfferEditorDialog(
    initialOffer: MinuteOffer?,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (MinuteOffer) -> Unit
) {
    var title by remember { mutableStateOf(initialOffer?.title ?: "") }
    var description by remember { mutableStateOf(initialOffer?.description ?: "") }
    var minutesStr by remember { mutableStateOf(initialOffer?.minutes?.takeIf { it > 0 }?.toString() ?: "50") }
    var smsStr by remember { mutableStateOf(initialOffer?.smsCount?.toString() ?: "20") }
    var priceStr by remember { mutableStateOf(initialOffer?.priceBdt?.takeIf { it > 0 }?.toString() ?: "100") }
    var validityStr by remember { mutableStateOf(initialOffer?.validityDays?.takeIf { it > 0 }?.toString() ?: "30") }
    var sortOrderStr by remember { mutableStateOf(initialOffer?.sortOrder?.toString() ?: "1") }
    var badgeText by remember { mutableStateOf(initialOffer?.badgeText ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialOffer == null) "নতুন মিনিট অফার লিখুন" else "অফার এডিট করুন") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(60) },
                    label = { Text("অফারের শিরোনাম *") },
                    placeholder = { Text("যেমন: সুপার ৫০ মিনিট প্যাক") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("offer_title_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(240) },
                    label = { Text("বিস্তারিত বিবরণ") },
                    placeholder = { Text("ইন্টারনেট ছাড়াই যেকোনো নাম্বারে কল ও SMS") },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("offer_desc_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minutesStr,
                        onValueChange = { minutesStr = it.filter(Char::isDigit).take(6) },
                        label = { Text("মিনিট *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("offer_minutes_input")
                    )
                    OutlinedTextField(
                        value = smsStr,
                        onValueChange = { smsStr = it.filter(Char::isDigit).take(6) },
                        label = { Text("SMS সংখ্যা") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("offer_sms_input")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = priceStr,
                        onValueChange = { priceStr = it.filter(Char::isDigit).take(7) },
                        label = { Text("দাম (৳) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("offer_price_input")
                    )
                    OutlinedTextField(
                        value = validityStr,
                        onValueChange = { validityStr = it.filter(Char::isDigit).take(4) },
                        label = { Text("মেয়াদ (দিন)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = badgeText,
                        onValueChange = { badgeText = it.take(24) },
                        label = { Text("ব্যাজ (যেমন: সেরা ডিল)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.4f)
                    )
                    OutlinedTextField(
                        value = sortOrderStr,
                        onValueChange = { sortOrderStr = it.filter(Char::isDigit).take(4) },
                        label = { Text("ক্রম") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(0.8f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val offer = MinuteOffer(
                        id = initialOffer?.id ?: "",
                        title = title.trim(),
                        description = description.trim(),
                        minutes = minutesStr.toLongOrNull() ?: 0L,
                        smsCount = smsStr.toLongOrNull() ?: 0L,
                        priceBdt = priceStr.toLongOrNull() ?: 0L,
                        validityDays = (validityStr.toLongOrNull() ?: 30L).coerceAtLeast(1L),
                        badgeText = badgeText.trim(),
                        sortOrder = sortOrderStr.toLongOrNull() ?: 1L,
                        active = initialOffer?.active ?: true
                    )
                    onSave(offer)
                },
                enabled = !isBusy && title.trim().length >= 2 && (minutesStr.toLongOrNull() ?: 0L) >= 1L,
                modifier = Modifier.testTag("save_offer_button")
            ) {
                Text("সেভ করুন")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("বাতিল")
            }
        }
    )
}

@Composable
fun AddCallerNumberDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    var phone by remember { mutableStateOf("+") }
    var label by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ভার্চুয়াল কলার-আইডি যোগ করুন") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.filter { c -> c.isDigit() || c == '+' }.take(24) },
                    label = { Text("ভার্চুয়াল নাম্বার *") },
                    placeholder = { Text("+14155550101") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("caller_number_input")
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(40) },
                    label = { Text("দেশ / গেটওয়ে লেবেল *") },
                    placeholder = { Text("USA Virtual / UK Route") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("caller_label_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(phone, label) },
                enabled = !isBusy && phone.length >= 7 && label.isNotBlank(),
                modifier = Modifier.testTag("save_caller_number_button")
            ) {
                Text("যোগ করুন")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        }
    )
}

@Composable
fun CreateVoucherDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, Long, Long) -> Unit
) {
    var customCode by remember { mutableStateOf("") }
    var minutesStr by remember { mutableStateOf("100") }
    var smsStr by remember { mutableStateOf("25") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("অটো-রিচার্জ ভাউচার পিন তৈরি") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = customCode,
                    onValueChange = { customCode = it.uppercase().take(32) },
                    label = { Text("কাস্টম পিন (খালি রাখলে অটো তৈরি হবে)") },
                    placeholder = { Text("ALO-5521-X9") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minutesStr,
                        onValueChange = { minutesStr = it.filter(Char::isDigit).take(6) },
                        label = { Text("মিনিট *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = smsStr,
                        onValueChange = { smsStr = it.filter(Char::isDigit).take(6) },
                        label = { Text("SMS") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        customCode,
                        minutesStr.toLongOrNull() ?: 10L,
                        smsStr.toLongOrNull() ?: 0L
                    )
                },
                enabled = !isBusy && (minutesStr.toLongOrNull() ?: 0L) >= 1L
            ) {
                Text("তৈরি করুন")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        }
    )
}

@Composable
fun DirectCreditUserDialog(
    user: UserAccount,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onCredit: (Long, Long) -> Unit
) {
    var minutesStr by remember { mutableStateOf("50") }
    var smsStr by remember { mutableStateOf("10") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${user.displayName}-কে ব্যালেন্স দিন") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("বর্তমান: ${user.minutesBalance} মিনিট • ${user.smsBalance} SMS")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minutesStr,
                        onValueChange = { minutesStr = it.filter(Char::isDigit).take(6) },
                        label = { Text("+মিনিট") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = smsStr,
                        onValueChange = { smsStr = it.filter(Char::isDigit).take(6) },
                        label = { Text("+SMS") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCredit(minutesStr.toLongOrNull() ?: 0L, smsStr.toLongOrNull() ?: 0L)
                },
                enabled = !isBusy && ((minutesStr.toLongOrNull() ?: 0L) > 0L || (smsStr.toLongOrNull() ?: 0L) > 0L)
            ) {
                Text("ক্রেডিট করুন")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        }
    )
}
