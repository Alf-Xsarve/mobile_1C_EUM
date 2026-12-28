package kg.euromashina.mobile.common.exchange

import kg.euromashina.mobile.metadataFixture
import org.junit.Assert.*
import org.junit.Test

class ODataSchemaTest {
    @Test fun readsCurrentEuromashinaMetadataFixture() {
        val schema = ODataSchema.parse(metadataFixture())
        assertTrue(schema.fields.getValue("Catalog_Номенклатура").containsAll(setOf("Ref_Key", "Description", "Code")))
        assertTrue(schema.fields.getValue("Catalog_Контрагенты").containsAll(setOf("Ref_Key", "Description", "Code")))
        val invoiceFields = setOf("Организация_Key", "Склад_Key", "ДоговорКонтрагента_Key", "БанковскийСчет_Key", "Товары")
        assertTrue(schema.fields.getValue("Document_СчетНаОплатуПокупателю").containsAll(invoiceFields))
    }

    @Test fun readsFieldsByEntitySetName() {
        val schema = ODataSchema.parse("""
            <edmx:Edmx xmlns:edmx="http://schemas.microsoft.com/ado/2007/06/edmx">
              <edmx:DataServices>
                <Schema xmlns="http://schemas.microsoft.com/ado/2009/11/edm" Namespace="StandardODATA" Alias="Self">
                  <EntityType Name="Catalog_Номенклатура">
                    <Property Name="Ref_Key" Type="Edm.Guid" />
                    <Property Name="Description" Type="Edm.String" />
                    <Property Name="Code" Type="Edm.String" />
                  </EntityType>
                  <EntityContainer Name="Container">
                    <EntitySet Name="Catalog_Номенклатура" EntityType="Self.Catalog_Номенклатура" />
                  </EntityContainer>
                </Schema>
              </edmx:DataServices>
            </edmx:Edmx>
        """.trimIndent())
        assertEquals(setOf("Ref_Key", "Description", "Code"), schema.fields["Catalog_Номенклатура"])
    }

    @Test fun rejectsExternalEntityDeclarations() {
        assertThrows(IllegalArgumentException::class.java) {
            ODataSchema.parse("<!DOCTYPE xml [<!ENTITY secret SYSTEM 'file:///secret'>]><xml>&secret;</xml>")
        }
    }

    @Test fun rejectsHtmlInsteadOfMetadata() {
        assertThrows(IllegalArgumentException::class.java) { ODataSchema.parse("<html><body>Login</body></html>") }
    }
}
