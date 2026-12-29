"""Mengubah bobot Cohere Transcribe 2.0 nano menjadi 4-bit: python ringkas_cohere.py <asal.onnx> <hasil.onnx> <timbangan.npz>

Aslinya hanya sebagian bobotnya yang 8-bit; 510 MB di penyandi dan 75 MB di dekoder masih 32-bit. Semuanya dijadikan
MatMulNBits simetris dengan blok 32, bentuk yang punya jalur khusus di CPU ARM. Timbangannya rata-rata kuadrat masukan
tiap matriks dari suara sungguhan (seperti imatrix llama.cpp), supaya galatnya jatuh di tempat yang jarang dipakai.
"""
import sys

import numpy as np
import onnx
from onnx import helper, numpy_helper

BLOK = 32

m = onnx.load(sys.argv[1])
timbangan = np.load(sys.argv[3])
g = m.graph
tetap = {i.name: i for i in g.initializer}
pembuat = {o: n for n in g.node for o in n.output}
pemakai = {i: n for n in reversed(g.node) for i in n.input}


def nilai(nama):
    return numpy_helper.to_array(tetap[nama]).astype(np.float32)


def ringkas(W, timbang):
    """W berbentuk (masuk, keluar). Mengembalikan bobot 4-bit dan skala tiap blok."""
    masuk, keluar = W.shape
    n = -(-masuk // BLOK)
    X = np.zeros((keluar, n * BLOK), np.float32)
    X[:, :masuk] = W.T
    X = X.reshape(keluar, n, BLOK)
    P = np.zeros(n * BLOK, np.float32)
    P[:masuk] = 1 if timbang is None else timbang / timbang.mean()
    P = P.reshape(1, n, BLOK) * np.sqrt((X**2).mean(-1, keepdims=True) + X**2)
    terjauh = np.take_along_axis(X, np.abs(X).argmax(-1)[..., None], -1)
    terbaik = None
    for f in (1.0, 0.92, 0.84, 0.76, 0.68):
        for ujung in (-8, 8):
            s = terjauh / ujung * f
            s = np.where(s == 0, 1, s)
            q = np.clip(np.rint(X / s), -8, 7)
            for _ in range(2):
                bawah = (P * q * q).sum(-1, keepdims=True)
                s2 = (P * X * q).sum(-1, keepdims=True) / np.where(bawah == 0, 1, bawah)
                s = np.where((bawah == 0) | (s2 == 0), s, s2)
                q = np.clip(np.rint(X / s), -8, 7)
            galat = (P * (q * s - X) ** 2).sum(-1, keepdims=True)
            if terbaik is None:
                terbaik = [galat, s, q]
            else:
                menang = galat < terbaik[0]
                terbaik = [np.where(menang, a, b) for a, b in zip((galat, s, q), terbaik)]
    q = (terbaik[2] + 8).astype(np.uint8)
    return q[..., 0::2] | (q[..., 1::2] << 4), terbaik[1][..., 0].astype(np.float32)


def matriks(nama, W, masuk, keluar, dari):
    q, skala = ringkas(np.ascontiguousarray(W), timbangan[dari] if dari in timbangan else None)
    baru.extend([numpy_helper.from_array(q, nama + "_nb"), numpy_helper.from_array(skala, nama + "_sk")])
    return helper.make_node(
        "MatMulNBits", [masuk, nama + "_nb", nama + "_sk"], [keluar], name=nama + "_nbits", domain="com.microsoft",
        K=W.shape[0], N=W.shape[1], bits=4, block_size=BLOK, accuracy_level=4,
    )


baru, ganti, buang = [], {}, set()
for n in g.node:
    nama = n.name.replace("/", "_")
    if n.op_type == "MatMulInteger":
        kuant = pembuat[n.input[0]]
        cast = pemakai[n.output[0]]
        kali = pemakai[cast.output[0]]
        skala = pembuat[next(i for i in kali.input if i != cast.output[0])]
        W = (nilai(n.input[1]) - nilai(n.input[3])) * nilai(next(i for i in skala.input if i in tetap))
        ganti[kali.output[0]] = [matriks(nama, W, kuant.input[0], kali.output[0], kuant.input[0])]
        buang |= {n.output[0], cast.output[0], skala.output[0]}
    elif n.op_type == "MatMul" and n.input[1] in tetap and len(tetap[n.input[1]].dims) == 2:
        ganti[n.output[0]] = [matriks(nama, nilai(n.input[1]), n.input[0], n.output[0], n.input[0])]
    elif n.op_type == "Conv" and list(tetap[n.input[1]].dims[2:]) == [1] and all(a.i == 1 for a in n.attribute if a.name == "group"):
        # Konvolusi selebar satu langkah sama saja dengan perkalian matriks.
        ganti[n.output[0]] = [
            helper.make_node("Transpose", [n.input[0]], [nama + "_t"], name=nama + "_tr1", perm=[0, 2, 1]),
            matriks(nama, nilai(n.input[1])[:, :, 0].T, nama + "_t", nama + "_h", n.input[0]),
            helper.make_node("Add", [nama + "_h", n.input[2]], [nama + "_b"], name=nama + "_bias"),
            helper.make_node("Transpose", [nama + "_b"], [n.output[0]], name=nama + "_tr2", perm=[0, 2, 1]),
        ]

simpul = [x for n in g.node if n.output[0] not in buang for x in ganti.get(n.output[0], [n])]
while True:  # buang yang keluarannya tidak dipakai lagi
    dipakai = {i for n in simpul for i in n.input if i} | {o.name for o in g.output}
    sisa = [n for n in simpul if any(o in dipakai for o in n.output)]
    if len(sisa) == len(simpul):
        break
    simpul = sisa
del g.node[:]
g.node.extend(simpul)
isi = [i for i in [*g.initializer, *baru] if i.name in dipakai]
del g.initializer[:]
g.initializer.extend(isi)
m.opset_import.append(helper.make_opsetid("com.microsoft", 1))
onnx.save(m, sys.argv[2])
print(len(ganti), "matriks")
