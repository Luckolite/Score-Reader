# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Rank synthetic tiles for a limited number of higher-detail rereads.

This is an offline experiment for our frozen v4 PyTorch parent. It predicts
change in notehead box errors, not correctness of decoded music. A new render
can supply more detail only when a higher resolution source exists.
"""
import argparse
from hashlib import sha256
import json
from pathlib import Path

import cv2
import numpy as np

from hard_scan_metrics import head_counts

PARENT = 'dece0e04c14552483427c00f81110f148f1dc5d46378b7953381bbb287ff178e'
FEATURES = ('sharpness', 'ink', 'unexplained', 'staff', 'head_pixels',
            'components', 'tiny', 'width', 'height', 'area_variation')
SIZE = 320
# A held-out seed range is fixed before any images are rendered. One pair per seed.
PARTITIONS = {'train': (310000, 256), 'pilot': (410000, 32), 'evaluation': (510000, 128)}


def digest(path):
    return sha256(Path(path).read_bytes()).hexdigest()


def render(seed):
    """Draw isolated geometric glyphs, recording each oval before compositing."""
    rng = np.random.default_rng(seed)
    page = np.full((SIZE, SIZE), rng.integers(215, 256), np.uint8)
    boxes = []
    for mid in (82, 238):
        gap = int(rng.integers(7, 18))
        ink = int(rng.integers(15, 166))
        rule = int(rng.integers(ink, 187))
        for dy in range(-2, 3):
            cv2.line(page, (8, mid + dy * gap), (311, mid + dy * gap),
                     rule, 1, cv2.LINE_AA)
        count = int(rng.integers(4, 10))
        for x in np.linspace(33, 287, count, dtype=int):
            x = int(x + rng.integers(-2, 3))
            step = int(rng.integers(-6, 7))
            y = mid + round(step * gap / 2)
            side = 1 if step >= 0 else -1
            if abs(step) == 6:
                cv2.line(page, (x - gap, y), (x + gap, y), ink, 1, cv2.LINE_AA)
            stem = x + side * round(.54 * gap)
            cv2.line(page, (stem, y), (stem, y - side * round(gap * 3)),
                     ink, 1, cv2.LINE_AA)
            mask = np.zeros((33, 33), np.uint8)
            axes = (round(gap * .62), round(gap * .42))
            cv2.ellipse(mask, (16, 16), axes, -24, 0, 360, 255, -1, cv2.LINE_AA)
            left, top, w, h = cv2.boundingRect((mask >= 128).astype(np.uint8))
            boxes.append((x + left - 16, y + top - 16, x + left - 16 + w, y + top - 16 + h))
            if rng.random() < .25:
                cv2.ellipse(mask, (16, 16), (axes[0] - 2, axes[1] - 2),
                            -24, 0, 360, 0, -1, cv2.LINE_AA)
            patch = page[y - 16:y + 17, x - 16:x + 17]
            patch[:] = patch + (ink - patch.astype(float)) * (mask / 255.)
    kind = ('clean', 'reduced', 'blur', 'both')[seed % 4]
    view = page.copy()
    if kind in ('reduced', 'both'):
        d = int(rng.integers(52, 220))
        view = cv2.resize(cv2.resize(view, (d, d), interpolation=cv2.INTER_AREA),
                          (SIZE, SIZE), interpolation=cv2.INTER_LINEAR)
    if kind in ('blur', 'both'):
        view = cv2.GaussianBlur(view, (0, 0), rng.uniform(.55, 2.85))
    return page, view, boxes, kind


def features(image, labels):
    """Use only the first image and its six-class mask. No seed or renderer labels."""
    _, _, stats, _ = cv2.connectedComponentsWithStats((labels == 2).astype(np.uint8))
    shapes = stats[1:]
    area = shapes[:, 4]
    ink = (255 - image) / 255.
    return [np.log1p(cv2.Laplacian(image, cv2.CV_32F).var()), ink.std(),
            np.mean((image < 160) & (labels == 0)), np.mean(labels == 4),
            np.mean(labels == 2), len(area), np.sum(area < 12),
            np.mean(shapes[:, 2]) if len(area) else 0,
            np.mean(shapes[:, 3]) if len(area) else 0,
            area.std() / area.mean() if len(area) else 0]


def collect(split, infer, seen):
    start, size = PARTITIONS[split]
    rows = []
    for seed in range(start, start + size):
        source, view, boxes, kind = render(seed)
        hashes = [sha256(p.tobytes()).hexdigest() for p in (source, view)]
        if seen.intersection(hashes):
            raise ValueError('Reused pixels at seed ' + str(seed))
        seen.update(hashes)
        first, detail = infer(view, source)
        counts = [head_counts(pred, boxes) for pred in (first, detail)]
        errors = [c['fp'] + c['fn'] for c in counts]
        rows.append(dict(seed=seed, kind=kind, hashes=hashes, counts=counts,
                         x=list(map(float, features(view, first))), gain=errors[0] - errors[1]))
    return rows


def fit(rows):
    x = np.array([r['x'] for r in rows])
    y = np.array([r['gain'] for r in rows])
    center, scale = x.mean(0), np.maximum(x.std(0), 1e-8)
    z = (x - center) / scale
    # Fixed ridge penalty. Only training examples influence normalization and fit.
    coef = np.linalg.solve(z.T @ z + 5 * np.eye(z.shape[1]), z.T @ (y - y.mean()))
    return dict(features=FEATURES, mean=center.tolist(), scale=scale.tolist(),
                intercept=float(y.mean()), weights=coef.tolist())


def evaluate(rows, model):
    x = np.array([r['x'] for r in rows])
    gain = np.array([r['gain'] for r in rows])
    scores = (x - model['mean']) / model['scale'] @ model['weights'] + model['intercept']
    limit = len(rows) // 4
    def result(indices):
        chosen = set(map(int, indices))
        outcomes = [r['counts'][int(i in chosen)] for i, r in enumerate(rows)]
        totals = {k: sum(c[k] for c in outcomes) for k in ('tp', 'fp', 'fn')}
        tp = totals['tp']
        errors = totals['fp'] + totals['fn']
        return dict(**totals, errors=errors, f1=2 * tp / max(1, 2 * tp + errors),
                    selected=len(chosen), helped=sum(1 for i in chosen if gain[i] > 0),
                    harmed=sum(1 for i in chosen if gain[i] < 0),
                    net_gain=sum(int(gain[i]) for i in chosen),
                    by_kind={k: sum(1 for i in chosen if rows[i]['kind'] == k)
                             for k in sorted({r['kind'] for r in rows})})
    return dict(initial=result([]), sharpness=result(np.argsort(x[:, 0], kind='stable')[:limit]),
                learned=result(np.argsort(-scores, kind='stable')[:limit]),
                random_expected_gain=float(gain.mean() * limit),
                all_detail=result(range(len(rows))))


def run(checkpoint, out, split, device):
    if digest(checkpoint) != PARENT:
        raise ValueError('Expected the published v4 checkpoint')
    import torch
    import model_v4
    import hard_scan_metrics
    cv2.setNumThreads(1)
    torch.set_num_threads(2)
    torch.manual_seed(1)
    if device == 'cuda':
        torch.cuda.set_per_process_memory_fraction(.25)
        torch.backends.cudnn.benchmark = False
        torch.backends.cudnn.deterministic = True
    frozen = model_v4.Segmenter()
    frozen.load_state_dict(torch.load(checkpoint, map_location='cpu', weights_only=True)['state_dict'])
    frozen.to(device).eval()

    @torch.inference_mode()
    def infer(first, detail):
        # The parent reads only channel zero and does not mix samples.
        tensor = torch.from_numpy(np.stack([first, detail])[:, None]).float().to(device)
        return frozen(tensor).argmax(1).byte().cpu().numpy()

    out.mkdir(parents=True, exist_ok=False)
    receipt = dict(parent=PARENT, partitions=PARTITIONS, held_out=split, device=device,
                   torch=torch.__version__, numpy=np.__version__, opencv=cv2.__version__,
                   scripts={Path(f).name: digest(f) for f in
                            (__file__, model_v4.__file__, hard_scan_metrics.__file__)})
    def save(name, data):
        path = out / (name + '.json')
        path.write_text(json.dumps(data, indent=2, allow_nan=False) + '\n', encoding='utf8')
        return digest(path)
    save('recipe', receipt)
    seen = set()
    train = collect('train', infer, seen)
    receipt['train_sha256'] = save('train', train)
    model = fit(train)
    receipt['model_sha256'] = save('ranker', model)
    held = collect(split, infer, seen)
    receipt['held_sha256'] = save(split, held)
    receipt['results'] = evaluate(held, model)
    if device == 'cuda':
        receipt['peak_allocated_bytes'] = torch.cuda.max_memory_allocated()
    save('report', receipt)
    print(json.dumps(receipt['results']))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--checkpoint', type=Path, default=Path(__file__).resolve().parents[1] / 'models/score-reader-v4-checkpoint.pt')
    parser.add_argument('--out', type=Path, required=True)
    parser.add_argument('--split', choices=['pilot', 'evaluation'], default='pilot')
    parser.add_argument('--device', choices=['cpu', 'cuda'], default='cpu')
    args = parser.parse_args()
    run(args.checkpoint, args.out, args.split, args.device)
