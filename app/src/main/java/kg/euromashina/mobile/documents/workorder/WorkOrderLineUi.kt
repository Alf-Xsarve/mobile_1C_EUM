package kg.euromashina.mobile.documents.workorder

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import java.math.BigDecimal
import kg.euromashina.mobile.R
import kg.euromashina.mobile.common.displayMoney
import kg.euromashina.mobile.common.parseDecimal
import kg.euromashina.mobile.common.theme.*

/** Quantity and price of one part or service. */
@Composable
internal fun LineEditor(line: EditedLine, onBack: () -> Unit, onDone: (quantity: BigDecimal, price: BigDecimal) -> Unit) {
    var quantityText by remember { mutableStateOf(line.quantity) }
    var priceText by remember { mutableStateOf(line.price) }
    val quantity = parseDecimal(quantityText)?.takeIf { it > BigDecimal.ZERO && it.scale() <= 3 }
    val price = parseDecimal(priceText)?.takeIf { it >= BigDecimal.ZERO && it.scale() <= 2 }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        ScreenBar(
            if (line.service) "Услуга" else "Деталь для ремонта",
            onBack,
            closeLabel = "Назад к заказ-наряду",
            closeIcon = R.drawable.ic_back,
        )
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Dimens.screen),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap),
        ) {
            Text(line.item.name, style = MaterialTheme.typography.titleLarge)
            NumberField(
                "Количество",
                quantityText,
                { quantityText = it },
                valid = quantity != null,
                rule = "Больше нуля, не более трёх знаков после запятой",
                tag = "invoice-line-quantity",
            )
            NumberField(
                "Цена, сом",
                priceText,
                { priceText = it },
                valid = price != null,
                rule = "Не меньше нуля, не более двух знаков после запятой",
                tag = "invoice-line-price",
            )
            if (quantity != null && price != null) {
                Text("Сумма: ${(quantity * price).displayMoney()}", style = MaterialTheme.typography.titleMedium)
            }
        }
        BottomPanel {
            MainButton(
                if (line.index == null) "Добавить" else "Сохранить строку",
                onClick = { if (quantity != null && price != null) onDone(quantity, price) },
                modifier = Modifier.fillMaxWidth(),
                enabled = quantity != null && price != null,
            )
        }
    }
}

/** The [rule] is shown only for a wrong value: an empty field is not an error yet. */
@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit, valid: Boolean, rule: String, tag: String) {
    val wrong = value.isNotBlank() && !valid
    OutlinedTextField(
        value,
        onChange,
        label = { Text(label) },
        singleLine = true,
        isError = wrong,
        supportingText = if (wrong) ({ Text(rule) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
}
