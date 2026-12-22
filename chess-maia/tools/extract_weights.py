#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Extract the CSSLab Maia-1900 Lc0 network (64x6-SE, CLASSICAL_112 input,
1858 policy moves, WDL value head) out of the official ONNX export
(lc0 0.32.1 `leela2onnx`) and pack it into a tiny JS-friendly format.

Why: onnxruntime-web is ~12 MB of WASM plus ~3.5 MB of model.  The network
itself only has ~1.6 M weights, so we ship the weights themselves (int8,
per-output-channel scales) and evaluate the graph with a hand written
conv/SE/fft-free implementation in plain JavaScript.  That keeps the whole
offline app at a couple of megabytes and needs no WASM at all.

Outputs
  src/model.js        int8 model + policy map  (production, committed)
  /tmp/maia-fp32.bin  float32 weights dump     (verification only, not committed)

Licence notes:
  * Maia weights: GPL-3.0, (c) CSSLab / University of Toronto
    https://github.com/CSSLab/maia-chess
  * ONNX export: lc0 0.32.1, GPL-3.0-or-later
  * ONNX Runtime is NOT used at runtime here.
"""
import base64
import hashlib
import json
import os
import sys

import numpy as np
import onnx
from onnx import numpy_helper

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
SRC_DIR = os.path.join(ROOT, "src")

ONNX_PATH = os.environ.get("MAIA_ONNX", "/tmp/work/bd/public/chess/engines/lc0/"
                           "v0.32.1-maia1900-r8/maia-1900.onnx")
REF_PATH = os.environ.get("MAIA_REF", os.path.join(os.path.dirname(ONNX_PATH), "evidence",
                                                   "native-reference.jsonl"))

# layer order of the residual tower
BLOCKS = 6


def b64_i16(arr: np.ndarray) -> str:
    return base64.b64encode(arr.astype("<i2").tobytes()).decode("ascii")


def b64_f32(arr: np.ndarray) -> str:
    return base64.b64encode(arr.astype("<f4").tobytes()).decode("ascii")


QUANT_MAX = 32767


def quantize_per_channel(w: np.ndarray, out_axis: int = 0):
    """symmetric int16, one scale per output channel (ошибка ~1e-4 относительной)"""
    w = w.astype(np.float32)
    moved = np.moveaxis(w, out_axis, 0)          # [oc, ...]
    flat = moved.reshape(moved.shape[0], -1)
    amax = np.abs(flat).max(axis=1)
    scale = np.where(amax > 0, amax / QUANT_MAX, 1.0).astype(np.float32)
    q = np.clip(np.rint(flat / scale[:, None]), -QUANT_MAX, QUANT_MAX).astype(np.int16)
    return q.reshape(moved.shape), scale


def main() -> int:
    model = onnx.load(ONNX_PATH)
    g = model.graph
    inits = {t.name: numpy_helper.to_array(t) for t in g.initializer}

    tensors = {}   # name -> (q int8 array, scale float32 array, layout)
    floats = {}    # verification dump: name -> float32 array

    def add_conv(name: str, kernel_key: str, bias_key: str):
        w = inits[kernel_key]                    # [oc, ic, ky, kx]
        assert w.ndim == 4 and w.shape[2] == 3 and w.shape[3] == 3, (name, w.shape)
        q, s = quantize_per_channel(w, 0)
        tensors[name] = dict(q=q.reshape(q.shape[0], -1), scale=s, kind="conv",
                             oc=int(w.shape[0]), ic=int(w.shape[1]), k=3,
                             bias=inits[bias_key].astype(np.float32))
        floats[name] = w.copy()

    def add_conv1x1(name: str, kernel_key: str, bias_key: str):
        w = inits[kernel_key]                    # [oc, ic, 1, 1]
        q, s = quantize_per_channel(w, 0)
        # represent as a 3x3 convolution with only the centre tap so one kernel works
        oc, ic = int(w.shape[0]), int(w.shape[1])
        qq = np.zeros((oc, ic, 9), dtype=np.int16)
        qq[:, :, 4] = q.reshape(oc, ic)
        tensors[name] = dict(q=qq, scale=s, kind="conv", oc=oc, ic=ic, k=3,
                             bias=inits[bias_key].astype(np.float32))
        floats[name] = w.reshape(oc, ic, 1, 1).copy()

    def add_fc(name: str, w_key: str, b_key: str):
        w = inits[w_key]                         # [in, out]
        q, s = quantize_per_channel(w, 1)
        tensors[name] = dict(q=q.reshape(-1), scale=s, kind="fc",
                             nin=int(w.shape[0]), nout=int(w.shape[1]),
                             bias=inits[b_key].astype(np.float32))
        floats[name] = w.copy()

    add_conv("inputconv", "/inputconv/w/kernel", "/inputconv/w/bias")
    for b in range(BLOCKS):
        add_conv(f"block{b}/conv1", f"/block{b}/conv1/w/kernel", f"/block{b}/conv1/w/bias")
        add_conv(f"block{b}/conv2", f"/block{b}/conv2/w/kernel", f"/block{b}/conv2/w/bias")
        add_fc(f"block{b}/se1", f"/block{b}/conv2/se/matmul1/w", f"/block{b}/conv2/se/add1/w")
        add_fc(f"block{b}/se2", f"/block{b}/conv2/se/matmul2/w", f"/block{b}/conv2/se/add2/w")
    add_conv("policy/conv1", "/policy/conv1/w/kernel", "/policy/conv1/w/bias")
    add_conv("policy/conv2", "/policy/conv2/w/kernel", "/policy/conv2/w/bias")
    add_conv1x1("value/conv", "/value/conv/w/kernel", "/value/conv/w/bias")
    add_fc("value/fc1", "/value/dense1/matmul/w", "/value/dense1/add/w")
    add_fc("value/fc2", "/value/dense2/matmul/w", "/value/dense2/add/w")

    biases = {}
    for key, val in inits.items():
        if key.endswith("/bias") or "/add" in key:
            biases[key] = val.astype(np.float32)

    mapping = inits["/const/mapping_table"].astype(np.int64)
    assert mapping.shape == (1858,), mapping.shape
    assert mapping.min() >= 0 and mapping.max() < 5120, (mapping.min(), mapping.max())

    # sha256 of the original ONNX for provenance
    with open(ONNX_PATH, "rb") as fh:
        sha = hashlib.sha256(fh.read()).hexdigest()
    print("onnx sha256:", sha)

    total = sum(t["q"].size for t in tensors.values())
    print("quantized weights:", total, "params")

    # ---- verification dump (float32, /tmp only) -------------------------
    fp = {}
    fp["inputconv/w"] = floats["inputconv"]
    fp["inputconv/b"] = biases["/inputconv/w/bias"]
    for b in range(BLOCKS):
        fp[f"block{b}/conv1/w"] = floats[f"block{b}/conv1"]
        fp[f"block{b}/conv1/b"] = biases[f"/block{b}/conv1/w/bias"]
        fp[f"block{b}/conv2/w"] = floats[f"block{b}/conv2"]
        fp[f"block{b}/conv2/b"] = biases[f"/block{b}/conv2/w/bias"]
        fp[f"block{b}/se1/w"] = floats[f"block{b}/se1"]
        fp[f"block{b}/se1/b"] = biases[f"/block{b}/conv2/se/add1/w"]
        fp[f"block{b}/se2/w"] = floats[f"block{b}/se2"]
        fp[f"block{b}/se2/b"] = biases[f"/block{b}/conv2/se/add2/w"]
    fp["policy/conv1/w"] = floats["policy/conv1"]
    fp["policy/conv1/b"] = biases["/policy/conv1/w/bias"]
    fp["policy/conv2/w"] = floats["policy/conv2"]
    fp["policy/conv2/b"] = biases["/policy/conv2/w/bias"]
    fp["value/conv/w"] = floats["value/conv"].reshape(32, 64)
    fp["value/conv/b"] = biases["/value/conv/w/bias"]
    fp["value/fc1/w"] = floats["value/fc1"]
    fp["value/fc1/b"] = biases["/value/dense1/add/w"]
    fp["value/fc2/w"] = floats["value/fc2"]
    fp["value/fc2/b"] = biases["/value/dense2/add/w"]
    fp["mapping"] = mapping.astype(np.int32)

    hdr = {}
    off = 0
    blob = bytearray()
    for name, arr in fp.items():
        a = np.ascontiguousarray(arr)
        hdr[name] = dict(off=off, shape=list(arr.shape), dtype=str(arr.dtype))
        blob += a.tobytes()
        off += a.nbytes
    with open("/tmp/maia-fp32.bin", "wb") as fh:
        fh.write(json.dumps(hdr).encode("utf-8") + b"\n")
        fh.write(bytes(blob))
    print("fp32 dump:", os.path.getsize("/tmp/maia-fp32.bin"), "bytes")

    # ---- production JS module -------------------------------------------
    policy_moves = None
    pm_path = os.path.join(os.path.dirname(ONNX_PATH), "policy-map.mjs")
    if os.path.exists(pm_path):
        txt = open(pm_path, encoding="utf-8").read()
        start = txt.index("[", txt.index("LC0_POLICY_MOVES"))
        end = txt.index("];", start)
        policy_moves = json.loads(txt[start:end + 1])
        assert len(policy_moves) == 1858, len(policy_moves)

    layers = []
    for name, t in tensors.items():
        entry = {"name": name, "kind": t["kind"], "q": b64_i16(t["q"]),
                 "s": b64_f32(t["scale"])}
        entry["b"] = b64_f32(t["bias"])
        if t["kind"] == "conv":
            entry.update(oc=t["oc"], ic=t["ic"], k=t["k"])
        else:
            entry.update(nin=t["nin"], nout=t["nout"])
        layers.append(entry)

    payload = {
        "format": "maia1900-int16-v1",
        "source": "CSSLab/maia-chess maia-1900.pb.gz via lc0 0.32.1 leela2onnx",
        "onnxSha256": sha,
        "blocks": BLOCKS,
        "channels": 64,
        "policy": 1858,
        "policyTemperature": 1.359,
        "mapping": list(int(x) for x in mapping),
        "policyMoves": policy_moves,
        "layers": layers,
    }

    os.makedirs(SRC_DIR, exist_ok=True)
    out = os.path.join(SRC_DIR, "model.js")
    with open(out, "w", encoding="utf-8") as fh:
        fh.write("/* Maia-1900 (CSSLab, GPL-3.0) - int16 weights packed for the offline chess app.\n")
        fh.write("   Generated by tools/extract_weights.py from the official lc0 ONNX export.\n")
        fh.write("   onnx sha256: %s */\n" % sha)
        fh.write("window.MAIA1900 = ")
        json.dump(payload, fh, separators=(",", ":"))
        fh.write(";\n")
    print("wrote", out, os.path.getsize(out), "bytes")
    return 0


if __name__ == "__main__":
    sys.exit(main())
