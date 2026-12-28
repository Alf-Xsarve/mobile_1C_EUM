package kg.euromashina.mobile.common.exchange

import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element

data class ODataType(val properties: Map<String, String>, val references: Map<String, String>, val base: String = "")

data class ODataSchema(
    val fields: Map<String, Set<String>>,
    val sets: Map<String, String> = emptyMap(),
    val types: Map<String, ODataType> = emptyMap(),
    val aliases: Map<String, String> = emptyMap(),
) {
    fun canonical(raw: String): String {
        val name = raw.removePrefix("Collection(").removeSuffix(")")
        val namespace = name.substringBeforeLast('.', "")
        return if (namespace.isBlank()) name else "${aliases[namespace] ?: namespace}.${name.substringAfterLast('.')}"
    }

    private fun hierarchy(type: String): List<ODataType> {
        val result = mutableListOf<ODataType>()
        val seen = mutableSetOf<String>()
        var name = canonical(type)
        while (name.isNotBlank() && seen.add(name)) {
            val definition = types[name] ?: break
            result += definition
            name = definition.base
        }
        return result
    }

    fun propertyType(type: String, field: String): String =
        hierarchy(type).firstNotNullOfOrNull { it.properties[field] }.orEmpty()

    fun collectionFor(type: String): String? = sets.entries.firstOrNull { it.value == canonical(type) }?.key

    fun referenceType(type: String, field: String): String? {
        val name = field.removeSuffix("_Key")
        hierarchy(type).firstNotNullOfOrNull { it.references[name] }?.let { return it }
        // 1C describes the references of a table part row in the entity type, not in its RowType twin.
        if (!type.endsWith("_RowType")) return null
        return hierarchy(type.removeSuffix("_RowType")).firstNotNullOfOrNull { it.references[name] }
    }

    companion object {
        fun parse(xml: String): ODataSchema {
            require(!xml.contains("<!DOCTYPE", true) && !xml.contains("<!ENTITY", true)) { "Небезопасное описание метаданных" }
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isExpandEntityReferences = false
            }
            val document = factory.newDocumentBuilder().parse(xml.byteInputStream())
            val schemas = document.all("Schema")
            val names = ODataSchema(emptyMap(), aliases = readAliases(schemas))
            val types = readTypes(schemas, names, readAssociations(schemas, names))
            val sets = readEntitySets(document, names)
            require(sets.isNotEmpty()) { "В ответе нет объектов OData. Проверьте адрес и публикацию" }
            val schema = ODataSchema(emptyMap(), sets, types, names.aliases)
            return schema.copy(fields = sets.mapValues { (_, type) ->
                schema.hierarchy(type).flatMap { it.properties.keys }.toSet()
            })
        }
    }
}

private val SET_NAME = Regex("^[\\p{L}_][\\p{L}\\p{N}_]*$")

private fun Document.all(tag: String): List<Element> {
    val nodes = getElementsByTagNameNS("*", tag)
    return (0 until nodes.length).map { nodes.item(it) as Element }
}

private fun Element.children(vararg tags: String): List<Element> =
    (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }.filter { it.localName in tags }

private fun readAliases(schemas: List<Element>): Map<String, String> = buildMap {
    schemas.forEach { schema ->
        val namespace = schema.getAttribute("Namespace")
        put(namespace, namespace)
        if (schema.hasAttribute("Alias")) put(schema.getAttribute("Alias"), namespace)
    }
}

/** For every association: the types at its ends by their role. */
private fun readAssociations(schemas: List<Element>, names: ODataSchema): Map<String, Map<String, String>> = buildMap {
    schemas.forEach { schema ->
        schema.children("Association").forEach { association ->
            val ends = association.children("End")
                .associate { it.getAttribute("Role") to names.canonical(it.getAttribute("Type")) }
            put("${schema.getAttribute("Namespace")}.${association.getAttribute("Name")}", ends)
        }
    }
}

private fun readTypes(
    schemas: List<Element>,
    names: ODataSchema,
    associations: Map<String, Map<String, String>>,
): Map<String, ODataType> {
    fun target(reference: Element): String? =
        if (reference.hasAttribute("Type")) names.canonical(reference.getAttribute("Type"))
        else associations[names.canonical(reference.getAttribute("Relationship"))]?.get(reference.getAttribute("ToRole"))

    return buildMap {
        schemas.forEach { schema ->
            schema.children("EntityType", "ComplexType").forEach { type ->
                val properties = type.children("Property")
                    .associate { it.getAttribute("Name") to names.canonical(it.getAttribute("Type")) }
                val references = type.children("NavigationProperty")
                    .mapNotNull { reference -> target(reference)?.let { reference.getAttribute("Name") to it } }
                    .toMap()
                put(
                    "${schema.getAttribute("Namespace")}.${type.getAttribute("Name")}",
                    ODataType(properties, references, names.canonical(type.getAttribute("BaseType"))),
                )
            }
        }
    }
}

private fun readEntitySets(document: Document, names: ODataSchema): Map<String, String> = document.all("EntitySet")
    .filter { SET_NAME.matches(it.getAttribute("Name")) }
    .associate { it.getAttribute("Name") to names.canonical(it.getAttribute("EntityType")) }
