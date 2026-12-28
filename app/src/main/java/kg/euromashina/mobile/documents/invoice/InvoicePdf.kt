package kg.euromashina.mobile.documents.invoice

import java.io.File

data class InvoicePdf(val orderId: String, val number: String, val file: File)
