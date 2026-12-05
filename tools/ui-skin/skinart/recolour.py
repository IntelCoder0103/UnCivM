"""Colour treatments for skin art."""
import numpy as np
from PIL import Image


def dim(img: Image.Image, grey: float = 0.6, dark: float = 0.7) -> Image.Image:
    """For disabled states: mixed `grey` of the way to its own luminance, then darkened to `dark`"""
    a = np.asarray(img.convert("RGBA"), float)
    rgb, alpha = a[..., :3], a[..., 3:]
    lum = (rgb @ np.array([0.299, 0.587, 0.114]))[..., None]
    out = (rgb * (1 - grey) + lum * grey) * dark
    return Image.fromarray(np.dstack([np.round(out), alpha]).astype(np.uint8), "RGBA")
