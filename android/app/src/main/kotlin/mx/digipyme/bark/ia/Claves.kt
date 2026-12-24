package mx.digipyme.bark.ia

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Guarda claves y permisos de conectores cifrados. La llave que los abre vive en el almacén seguro de Android
 * y no se puede sacar de este teléfono, así que el archivo por sí solo no sirve de nada.
 * Nada de aquí se escribe en registros, copias ni en la memoria que se exporta.
 */
class Claves(ctx: Context) {
    private val datos = ctx.getSharedPreferences("bark_claves", Context.MODE_PRIVATE)

    fun tiene(nombre: String) = datos.contains(nombre)

    fun guardar(nombre: String, valor: String) {
        val v = valor.trim(); if (v.isEmpty()) return borrar(nombre)
        val c = Cipher.getInstance(MODO).apply { init(Cipher.ENCRYPT_MODE, llave()); updateAAD(nombre.toByteArray()) }
        val cifrado = c.doFinal(v.toByteArray())
        check(datos.edit().putString(nombre, Base64.encodeToString(c.iv + cifrado, Base64.NO_WRAP)).commit()) { "No pude guardar la clave." }
    }

    /** null si no hay, o si Android perdió la llave (por ejemplo, al restaurar en otro teléfono): entonces se vuelve a pedir. */
    fun leer(nombre: String): String? {
        val b = datos.getString(nombre, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        return try {
            Cipher.getInstance(MODO).run { init(Cipher.DECRYPT_MODE, llave(), GCMParameterSpec(128, b, 0, 12)); updateAAD(nombre.toByteArray()); doFinal(b, 12, b.size - 12).decodeToString() }
        } catch (e: java.security.GeneralSecurityException) { borrar(nombre); null }
    }

    fun borrar(nombre: String) { datos.edit().remove(nombre).commit() }

    private fun llave(): SecretKey = synchronized(ALIAS) {
        val k = KeyStore.getInstance(ALMACEN).apply { load(null) }
        (k.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ALMACEN).run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }

    private companion object { const val ALMACEN = "AndroidKeyStore"; const val ALIAS = "bark_claves"; const val MODO = "AES/GCM/NoPadding" }
}
