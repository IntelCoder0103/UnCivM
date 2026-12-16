"""Smooth random noise for natural, patchy borders (textured sets): snow thinning out in drifts, rock breaking up
into the ground. Deterministic per seed, so both tiles of an edge draw the same pattern."""
from functools import lru_cache

import numpy as np
from scipy import ndimage

LATTICE = 64


@lru_cache(maxsize=None)
def _lattice(seed: int) -> np.ndarray:
    return np.random.default_rng(seed).uniform(-1, 1, (LATTICE, LATTICE)).astype(np.float32)


def fbm(x, y, seed: int, scale: float = 18.0, octaves: int = 3) -> np.ndarray:
    """Fractal noise of about -1..1 at points (x, y) in pixels; `scale` = px per feature of the coarsest octave."""
    if np.ndim(x) == 0 and np.ndim(y) == 0:
        return float(fbm(np.array([x]), np.array([y]), seed, scale, octaves)[0])
    x = np.asarray(x, np.float32)
    y = np.asarray(y, np.float32)
    total = np.zeros(np.broadcast(x, y).shape, np.float32)
    norm = 0.0
    for o in range(octaves):
        f = 2 ** o / scale
        amp = 0.5 ** o
        coords = np.stack([np.broadcast_to(y * f, total.shape), np.broadcast_to(x * f, total.shape)])
        total += amp * ndimage.map_coordinates(_lattice(seed + 101 * o), coords, order=3, mode="grid-wrap")
        norm += amp
    return np.clip(total / norm * 1.6, -1, 1)
