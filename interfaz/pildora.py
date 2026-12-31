"""
pildora.py
Indicador flotante de «siempre atento»: una pastilla pequeña que siempre dice qué hace Bark.

Verde = esperando su nombre · azul = te está escuchando · amarillo = pensando · morado = hablando
Rojo = micrófono apagado de verdad.
Clic: silenciar o volver a escuchar. Arrastrar: moverla. Clic derecho: menú.
"""

from __future__ import annotations

import queue
import tkinter as tk

from nucleo import permisos

ASPECTO = {
    "atento": ("#35d07f", "Bark · atento"),
    "capturando": ("#3aa8ff", "Te escucho…"),
    "pensando": ("#f2c14e", "Pensando…"),
    "hablando": ("#b98cff", "Hablando · di «Bark» para interrumpir"),
    "silenciado": ("#ff5a5a", "Micrófono apagado · clic para escuchar"),
    "apagado": ("#777777", "Cerrando…"),
}
_FONDO = "#0b1622"


class Pildora:
    def __init__(self, motor, al_abrir_bark=None, al_encima=None):
        self.motor = motor
        self.al_abrir_bark = al_abrir_bark
        self._estados: queue.Queue = queue.Queue()
        self.raiz = tk.Tk()
        self.raiz.title("Bark")
        self.raiz.overrideredirect(True)
        self.raiz.attributes("-topmost", True)
        try:
            self.raiz.attributes("-alpha", 0.92)
        except tk.TclError:
            pass
        self.raiz.configure(bg=_FONDO)
        self.punto = tk.Label(self.raiz, text="●", bg=_FONDO, fg=ASPECTO["atento"][0], font=("Segoe UI", 12))
        self.punto.pack(side="left", padx=(10, 4), pady=4)
        self.texto = tk.Label(self.raiz, text=ASPECTO["atento"][1], bg=_FONDO, fg="#d8ecff", font=("Segoe UI", 9))
        self.texto.pack(side="left", padx=(0, 12), pady=4)
        self.menu = tk.Menu(self.raiz, tearoff=0)
        self.menu.add_command(label="Silenciar / escuchar", command=self.alternar)
        if al_encima:
            self.menu.add_command(label="Bark aquí encima    Ctrl+Alt+B", command=al_encima)
        if al_abrir_bark:
            self.menu.add_command(label="Abrir Bark", command=al_abrir_bark)
        self.menu.add_separator()
        self.menu.add_command(label="Cerrar Bark", command=self.cerrar)
        for pieza in (self.raiz, self.punto, self.texto):
            pieza.bind("<ButtonPress-1>", self._presionar)
            pieza.bind("<B1-Motion>", self._arrastrar)
            pieza.bind("<ButtonRelease-1>", self._soltar)
            pieza.bind("<Button-3>", lambda e: self.menu.tk_popup(e.x_root, e.y_root))
        self._movida = False
        self._origen = (0, 0)
        self._colocar()
        self.raiz.after(80, self._revisar)

    def _colocar(self) -> None:
        self.raiz.update_idletasks()
        guardada = permisos.preferencia("pildora_posicion")
        ancho, alto = self.raiz.winfo_screenwidth(), self.raiz.winfo_screenheight()
        try:
            x, y = int(guardada[0]), int(guardada[1])
            if not (0 <= x < ancho - 40 and 0 <= y < alto - 20):
                raise ValueError
        except (TypeError, ValueError, IndexError):
            x, y = ancho - self.raiz.winfo_reqwidth() - 24, alto - 110
        self.raiz.geometry(f"+{x}+{y}")

    def _no_salirse(self) -> None:
        """Los textos largos ensanchan la píldora: se corre a la izquierda para que quepan completos."""
        self.raiz.update_idletasks()
        limite = self.raiz.winfo_screenwidth() - self.raiz.winfo_reqwidth() - 8
        if self.raiz.winfo_x() > limite:
            self.raiz.geometry(f"+{max(0, limite)}+{self.raiz.winfo_y()}")

    def mostrar_estado(self, estado: str) -> None:
        """Se puede llamar desde cualquier hilo."""
        self._estados.put(estado)

    def _revisar(self) -> None:
        try:
            while True:
                estado = self._estados.get_nowait()
                color, texto = ASPECTO.get(estado, ASPECTO["atento"])
                self.punto.config(fg=color)
                self.texto.config(text=texto)
                if estado == "apagado":
                    self.raiz.destroy()
                    return
                self._no_salirse()
        except queue.Empty:
            pass
        if self.motor.salir.is_set():
            self.raiz.destroy()
            return
        self.raiz.after(80, self._revisar)

    def _presionar(self, evento) -> None:
        self._movida = False
        self._origen = (evento.x_root - self.raiz.winfo_x(), evento.y_root - self.raiz.winfo_y())
        self._inicio = (evento.x_root, evento.y_root)

    def _arrastrar(self, evento) -> None:
        if abs(evento.x_root - self._inicio[0]) + abs(evento.y_root - self._inicio[1]) > 5:
            self._movida = True
        if self._movida:
            self.raiz.geometry(f"+{evento.x_root - self._origen[0]}+{evento.y_root - self._origen[1]}")

    def _soltar(self, _evento) -> None:
        if self._movida:
            permisos.guardar_preferencia("pildora_posicion", [self.raiz.winfo_x(), self.raiz.winfo_y()])
        else:
            self.alternar()

    def alternar(self) -> None:
        self.motor.silenciar(not self.motor.silenciado.is_set())

    def cerrar(self) -> None:
        self.motor.terminar()

    def ejecutar(self) -> None:
        self.raiz.mainloop()
