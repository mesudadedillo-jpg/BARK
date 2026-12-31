package mx.digipyme.bark

import android.content.Context

/** Servicio de Android que siempre existe en un teléfono. */
inline fun <reified T : Any> Context.sistema(): T = getSystemService(T::class.java) as T
