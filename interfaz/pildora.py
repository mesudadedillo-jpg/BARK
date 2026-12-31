"""
pildora.py
Indicador flotante de «siempre atento»: una pastilla pequeña que siempre dice qué hace Bark.

El logo cambia de color: cian = esperando su nombre o escuchándote · morado = pensando · magenta = hablando
Gris = micrófono apagado de verdad.
Clic: silenciar o volver a escuchar. Arrastrar: moverla. Clic derecho: menú.
"""

from __future__ import annotations

import queue
import tkinter as tk

from nucleo import pantalla, permisos

ASPECTO = {
    "atento": (pantalla.METAL, "Bark · atento"),
    "capturando": (pantalla.LINEA, "Te escucho…"),
    "pensando": (pantalla.PENSANDO, "Pensando…"),
    "hablando": (pantalla.HABLANDO, "Hablando · di «Bark» para interrumpir"),
    "silenciado": (pantalla.BORDE, "Micrófono apagado · clic para escuchar"),
    "apagado": (pantalla.BORDE, "Cerrando…"),
}
_FONDO = pantalla.PANEL


class Pildora:
    def __init__(self, motor, al_abrir_bark=None, al_encima=None):
        self.motor = motor
        self.al_abrir_bark = al_abrir_bark
        self._estados: queue.Queue = queue.Queue()
        pantalla.nitido()
        self.raiz = tk.Tk()
        self.k, self._vueltas, self._luces = pantalla.escala(self.raiz), 0, {}
        self.raiz.title("Bark")
        self.raiz.overrideredirect(True)
        self.raiz.attributes("-topmost", True)
        try:
            self.raiz.attributes("-alpha", 0.96)
        except tk.TclError:
            pass
        self.raiz.configure(bg=_FONDO)
        self._corta = pantalla.hacer_placa(self.raiz, int(9 * self.k))
        self.punto = tk.Label(self.raiz, text="●", bg=_FONDO, fg="#00cfff", font=("Segoe UI", 12), bd=0)
        self.punto.pack(side="left", padx=(int(12 * self.k), int(4 * self.k)), pady=int(6 * self.k))
        self._luz("atento")
        self.texto = tk.Label(self.raiz, text=ASPECTO["atento"][1], bg=_FONDO, fg=pantalla.TEXTO, font=(pantalla.TECNICA, 10))
        self.texto.pack(side="left", padx=(0, int(18 * self.k)), pady=int(6 * self.k))
        self.menu = tk.Menu(self.raiz, tearoff=0, bg=pantalla.ALTO, fg=pantalla.TEXTO, activebackground=pantalla.CONTROL, activeforeground=pantalla.TEXTO, bd=0, relief="flat", font=("Segoe UI", 10))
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

    def _luz(self, estado: str) -> None:
        """El logo con el color de lo que está haciendo, y la orilla a juego."""
        try:
            from PIL import ImageTk
            if estado not in self._luces:
                self._luces[estado] = ImageTk.PhotoImage(pantalla.logo(max(20, int(24 * self.k)), estado, _FONDO), master=self.raiz)
            self.punto.config(image=self._luces[estado], text="")
        except Exception:  # noqa: BLE001 - sin Pillow queda el punto de texto
            self.punto.config(fg=ASPECTO.get(estado, ASPECTO["atento"])[0])
        self._corta(ASPECTO.get(estado, ASPECTO["atento"])[0])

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
                _, texto = ASPECTO.get(estado, ASPECTO["atento"])
                self._luz(estado if estado in ASPECTO else "atento")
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
        self._vueltas += 1
        if self._vueltas % 8 == 0:  # mientras presentas no se ve nada encima
            si = pantalla.presentando()
            if si != getattr(self, "_escondida", False):
                self._escondida = si
                self.raiz.withdraw() if si else self.raiz.deiconify()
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
