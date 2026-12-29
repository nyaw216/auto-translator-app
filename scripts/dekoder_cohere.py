"""Menyiapkan dekoder Cohere Transcribe 2.0 nano untuk HP: python dekoder_cohere.py <asal.onnx> <hasil.onnx>

1. Panjang ingatannya dibuat bebas. Aslinya selalu 1.024 langkah, dan semuanya disalin untuk setiap token.
2. Perhatian silang lapis 1 dikeluarkan sebagai "perhatian". Kepala pertamanya menunjuk saat tiap token diucapkan.
"""
import sys
import onnx
from onnx import TensorProto, helper

m = onnx.load(sys.argv[1])
g = m.graph
for x in [*g.input, *g.output]:
    if "self" in x.name:
        d = x.type.tensor_type.shape.dim[3]
        d.ClearField("dim_value")
        d.dim_param = "panjang"
del g.value_info[:]
silang = [n for n in g.node if n.op_type == "Softmax" and "layers.1" in n.name][1]
g.node.append(helper.make_node("Identity", [silang.output[0]], ["perhatian"]))
g.output.append(helper.make_tensor_value_info("perhatian", TensorProto.FLOAT, ["batch", 8, "n_tokens", "T_enc"]))
onnx.save(m, sys.argv[2])
