"""Servicio de voz independiente de la interfaz: Bark siempre atento, con su pastilla en pantalla."""

import os
import subprocess
import sys
import threading

from config import config
from acciones import comandos
from nucleo import atento
from nucleo.cerebro import configurar_solicitador_permiso, procesar_mensaje
from nucleo.escuchar import VozNoDisponible, ejecutar_modo_voz, solicitar_permiso_por_voz


RUTA_PID = os.path.join(config.CARPETA_BD, "bark_asistente.pid")


def _pid_sigue_activo(pid: int) -> bool:
    if sys.platform == "win32":
        # En Windows os.kill(pid, 0) manda un Ctrl+C en lugar de solo preguntar.
        import ctypes
        from ctypes import wintypes
        nucleo = ctypes.windll.kernel32
        nucleo.OpenProcess.restype = wintypes.HANDLE
        proceso = nucleo.OpenProcess(0x1000, False, pid)  # PROCESS_QUERY_LIMITED_INFORMATION
        if not proceso:
            return False
        codigo = wintypes.DWORD()
        vivo = bool(nucleo.GetExitCodeProcess(wintypes.HANDLE(proceso), ctypes.byref(codigo))) and codigo.value == 259
        nucleo.CloseHandle(wintypes.HANDLE(proceso))
        return vivo
    try:
        os.kill(pid, 0)
        return True
    except OSError:
        return False


def asistente_ya_activo() -> bool:
    try:
        with open(RUTA_PID, "r", encoding="utf-8") as archivo:
            activo = _pid_sigue_activo(int(archivo.read().strip()))
        if not activo:
            try:
                os.remove(RUTA_PID)
            except OSError:
                pass
        return activo
    except (OSError, ValueError):
        return False


def abrir_interfaz() -> None:
    """Abre la ventana completa y cede el micrófono: nunca hay dos Bark escuchando."""
    subprocess.Popen([sys.executable, "-B", os.path.join(config.CARPETA_BASE, "iniciar_bark.pyw")],
                     cwd=config.CARPETA_BASE, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))


def encender_atajo() -> None:
    """Ctrl + Alt + B: Bark aparece sobre el programa que se esté usando."""
    from conectores import ventanas
    from nucleo import mirada
    mirada.atajo(ventanas.encima)


def _encima() -> None:
    from conectores import ventanas
    threading.Thread(target=ventanas.encima, daemon=True).start()


def _ejecutar_atento() -> None:
    motor = atento.Atento(procesar_mensaje, hablar=atento.hablar_atento)
    configurar_solicitador_permiso(motor.pedir_permiso)
    try:
        from interfaz.pildora import Pildora
        pildora = Pildora(motor, al_abrir_bark=lambda: (motor.terminar(), abrir_interfaz()), al_encima=_encima)
    except Exception as error:  # sin pantalla: se queda atento igual
        print(f"Bark: sin indicador en pantalla ({error}).")
        atento.ejecutar(motor)
        return
    motor.al_estado = pildora.mostrar_estado
    encender_atajo()
    fallo: list[Exception] = []

    def escuchar() -> None:
        try:
            atento.ejecutar(motor)
        except Exception as error:
            fallo.append(error)
            motor.terminar()

    hilo = threading.Thread(target=escuchar, name="bark-atento", daemon=True)
    hilo.start()
    pildora.ejecutar()
    motor.terminar()
    hilo.join(timeout=3)
    if fallo:
        raise VozNoDisponible(str(fallo[0]))


def ejecutar_servicio() -> None:
    os.makedirs(config.CARPETA_BD, exist_ok=True)
    # O_EXCL evita que dos clics rápidos creen dos oyentes de micrófono.
    try:
        descriptor = os.open(RUTA_PID, os.O_WRONLY | os.O_CREAT | os.O_EXCL)
        with os.fdopen(descriptor, "w", encoding="utf-8") as archivo:
            archivo.write(str(os.getpid()))
    except FileExistsError:
        if asistente_ya_activo():
            print("Bark ya está escuchando en segundo plano.")
            return
        return ejecutar_servicio()
    try:
        listo, motivo = atento.disponible()
        if listo:
            _ejecutar_atento()
        else:
            print(f"Bark: {motivo} Uso el modo de voz anterior.")
            configurar_solicitador_permiso(solicitar_permiso_por_voz)
            ejecutar_modo_voz(procesar_mensaje)
    except VozNoDisponible as error:
        print(f"Bark: {error}")
    finally:
        configurar_solicitador_permiso(comandos.pedir_permiso_usuario)
        try:
            if open(RUTA_PID, encoding="utf-8").read().strip() == str(os.getpid()):
                os.remove(RUTA_PID)
        except OSError:
            pass


def iniciar_en_segundo_plano() -> str:
    if asistente_ya_activo():
        return "Bark ya está escuchando en segundo plano."
    argumentos = [sys.executable, os.path.join(config.CARPETA_BASE, "main.py"), "--asistente"]
    bandera = getattr(subprocess, "CREATE_NO_WINDOW", 0)
    try:
        subprocess.Popen(argumentos, cwd=config.CARPETA_BASE, creationflags=bandera)
        return "Bark quedó atento: di «Bark» y tu orden. Haz clic en su pastilla para apagar el micrófono."
    except OSError as error:
        return f"No pude iniciar Bark en segundo plano: {error}"
