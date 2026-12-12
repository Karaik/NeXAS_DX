"""Prepare Tooru's transparent menu mecha with the upstream waifu2x art upconv_7 weights."""

import argparse
import json
from pathlib import Path

import numpy as np
from PIL import Image
from scipy.ndimage import distance_transform_edt
import torch
import torch.nn.functional as F


ROOT = Path(__file__).resolve().parents[2]
ART = ROOT / "target/bfe-tmp/art"
IMAGES = Path("D:/BDY/NeXAS_Resources/bfe_resources/image")


@torch.inference_mode()
def upscale(image, weights):
    """Pad transparent RGB from its nearest opaque pixel so that the silhouette stays clean."""
    data = np.asarray(image.convert("RGBA"))
    indices = distance_transform_edt(data[:, :, 3] == 0, return_distances=False, return_indices=True)
    colors = data[indices[0], indices[1], :3]
    rgb = torch.from_numpy(colors).permute(2, 0, 1).float().div_(255).unsqueeze(0)
    # Six unpadded 3x3 layers followed by a stride-two 4x4 deconvolution.
    rgb = F.pad(rgb, (7, 7, 7, 7), mode="replicate")
    for layer in weights:
        kernel = torch.tensor(layer["weight"], dtype=rgb.dtype)
        bias = torch.tensor(layer["bias"], dtype=rgb.dtype)
        if layer["class_name"] == "nn.SpatialConvolutionMM":
            rgb = F.leaky_relu(F.conv2d(rgb, kernel, bias), 0.1, inplace=True)
        elif layer["class_name"] == "nn.SpatialFullConvolution":
            rgb = F.conv_transpose2d(rgb, kernel, bias, stride=layer["dW"], padding=layer["padW"])
        else:
            raise ValueError(layer["class_name"])
    result = Image.fromarray(rgb[0].clamp_(0, 1).mul_(255).round_().byte().permute(1, 2, 0).numpy())
    if result.size != (image.width * 2, image.height * 2):
        raise ValueError("Expected the waifu2x art upconv_7 2x model")
    result.putalpha(image.getchannel("A").resize(result.size, Image.Resampling.BICUBIC))
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model", type=Path, default=ART / "scale2.0x_model.json")
    parser.add_argument("--publish", action="store_true")
    args = parser.parse_args()
    torch.set_num_threads(3)
    model = json.loads(args.model.read_bytes())
    with Image.open(IMAGES / "TOORU_MEKA_SOURCE.png") as original:
        result = upscale(original.convert("RGBA"), model)
    ART.mkdir(parents=True, exist_ok=True)
    preview = ART / "TOORU_MEKA.png"
    result.save(preview)
    if args.publish:
        path = IMAGES / preview.name
        if path.exists() and path.read_bytes() != preview.read_bytes():
            raise FileExistsError(path)
        if not path.exists():
            with path.open("xb") as dest:
                dest.write(preview.read_bytes())
    print(preview, result.size)


if __name__ == "__main__":
    main()
