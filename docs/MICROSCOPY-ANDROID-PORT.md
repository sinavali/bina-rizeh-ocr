# Microscopy LiteRT Android port

The upstream repository contains three neural weights and a vocabulary. These files are not by themselves a page OCR implementation.

## Required files
- reader.tflite: CTC recognizer, width signatures 256–4096
- det_main.tflite and det_print.tflite: page line detectors
- vocab.json: 1,617-symbol vocabulary

## Pipeline to port
1. Decode image/PDF page. Resize longest side to at most 1024, dimensions multiples of 32; RGB normalized to [-1, 1].
2. Run both detector branches (NHWC input; half-resolution probability map output).
3. Threshold maps at 0.3 and 0.2; 8-connected components, minimum area 4; fit/expand line rectangles using upstream factors.
4. Sort columns right-to-left, then lines top-to-bottom.
5. Crop with upstream margins, resize to 64px high, invert to ink=1, pad to correct reader width signature and pass true width.
6. Greedy CTC decode, apply Bina RTL logical-order conversion, confidence filter at 0.5, remove duplicates/noise, compare detector branches.

## Validation gates
- Verify tensor names, shapes, signature names and output classes against actual model files.
- Port upstream resize/crop/ordering/RTL helpers faithfully.
- Compare intermediate detector maps, crops and decoded strings against upstream reference outputs.
- Run the upstream 193-crop and 50-page development sets; report CER by category.
- Test on physical Android hardware, including memory pressure, thermal throttling and long PDF batches.

Do not enable OCR until these gates pass. Upstream reports Linux CPU validation; Android device performance is not established.
