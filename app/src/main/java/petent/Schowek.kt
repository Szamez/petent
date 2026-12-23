package petent

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Wpisane dane leżą tylko w telefonie, zaszyfrowane kluczem z Android Keystore. */
class Schowek(pliki: File, podreczne: File, private val klucz: () -> SecretKey = ::kluczTelefonu) {
    private val kat = File(pliki, "szkice")
    private val gotowe = File(podreczne, "gotowe")
    private val ser = MapSerializer(String.serializer(), String.serializer())

    private fun zapisz(n: String, b: ByteArray) {
        kat.mkdirs(); val c = Cipher.getInstance(ALG).apply { init(Cipher.ENCRYPT_MODE, klucz()) }
        val tmp = File(kat, "$n.tmp"); tmp.writeBytes(c.iv + c.doFinal(b)); if (!tmp.renameTo(File(kat, n))) throw java.io.IOException("Nie udało się zapisać danych")
    }
    private fun czytaj(n: String): ByteArray? = File(kat, n).takeIf { it.exists() }?.readBytes()?.let { b -> Cipher.getInstance(ALG).apply { init(Cipher.DECRYPT_MODE, klucz(), GCMParameterSpec(128, b, 0, 12)) }.doFinal(b, 12, b.size - 12) }

    fun wczytaj(id: String): Map<String, String> = czytaj("$id.dane")?.let { JSON.decodeFromString(ser, it.decodeToString()) } ?: emptyMap()
    fun zapisz(id: String, w: Map<String, String>) { val n = w.filterValues { it.isNotBlank() }; if (n.isEmpty()) File(kat, "$id.dane").delete() else zapisz("$id.dane", JSON.encodeToString(ser, n).encodeToByteArray()) }
    fun foto(id: String): Bitmap? = czytaj("$id.foto")?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    fun zapiszFoto(id: String, b: Bitmap?) { if (b == null) File(kat, "$id.foto").delete() else zapisz("$id.foto", ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()) }
    fun zaczete(): List<String> = (kat.listFiles() ?: emptyArray()).filter { it.extension == "dane" }.sortedByDescending { it.lastModified() }.map { it.nameWithoutExtension }
    fun usun(id: String) { File(kat, "$id.dane").delete(); File(kat, "$id.foto").delete(); usunGotowe() }
    fun usunWszystko() { kat.deleteRecursively(); usunGotowe() }
    fun usunGotowe() { gotowe.deleteRecursively() }

    companion object {
        /** Do szkicu dopisujemy wzór i nazwy rubryk, żeby po zmianie druku wpisy nie trafiły pod te same numery w innym miejscu. */
        private fun podpis(p: Pole) = "${p.sek}|${p.t}|${p.typ}"
        fun zOpisem(d: Dokument, w: Map<String, String>) = w.filterValues { it.isNotBlank() }.let { n -> if (n.isEmpty()) n else n + ("#wzor" to d.wersja) + d.pola.filter { it.id in n }.associate { "#" + it.id to podpis(it) } }
        /** Wpisy ze szkicu i liczba tych, których nie ma gdzie przenieść (-1: ten sam wzór). */
        fun przenies(d: Dokument, x: Map<String, String>): Pair<Map<String, String>, Int> {
            val w = x.filterKeys { !it.startsWith("#") }; if ((x["#wzor"] ?: d.wersja) == d.wersja) return w to -1
            val n = w.mapNotNull { (id, v) -> d.pola.filter { podpis(it) == x["#$id"] }.let { l -> l.find { it.id == id } ?: l.singleOrNull() }?.let { it.id to v } }.toMap()
            return n to w.size - n.size
        }
        private const val ALG = "AES/GCM/NoPadding"
        private fun kluczTelefonu(): SecretKey {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey("petent", null) as? SecretKey)?.let { return it }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder("petent", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            }.generateKey()
        }
    }
}
