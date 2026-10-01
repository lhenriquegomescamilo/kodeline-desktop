# Draws the installers' icons from the Kodeline logo (the landing page's favicon.svg, 32x32
# units) with Pillow, since no SVG renderer is assumed: `python3 app/icons/generate.py`.
# macOS gets the logo at 824 of 1024 px, the size of Apple's icon grid, so it matches the Dock.
import pathlib
import subprocess
import tempfile

from PIL import Image, ImageDraw

HERE = pathlib.Path(__file__).parent
INDIGO, WHITE, AMBER = "#4f46e5", "#ffffff", "#f59e0b"
SUPERSAMPLE = 4


def logo(size: int, margin: int) -> Image.Image:
    canvas = size * SUPERSAMPLE
    s = (size - 2 * margin) * SUPERSAMPLE / 32
    o = margin * SUPERSAMPLE

    def p(x: float, y: float) -> tuple[float, float]:
        return o + x * s, o + y * s

    def circle(x: float, y: float, r: float, fill: str) -> None:
        cx, cy = p(x, y)
        draw.ellipse((cx - r * s, cy - r * s, cx + r * s, cy + r * s), fill=fill)

    image = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((*p(0, 0), *p(32, 32)), radius=7 * s, fill=INDIGO)
    width = round(2.2 * s)
    draw.line([p(8, 22), p(14, 11), p(20, 19), p(25, 9)], fill=WHITE, width=width, joint="curve")
    draw.line([p(8, 22), p(20, 19)], fill=WHITE, width=width)
    # The circles also cover the line ends, where the SVG has round caps.
    for x, y in [(8, 22), (14, 11), (20, 19)]:
        circle(x, y, 2.8, WHITE)
    circle(25, 9, 3.2, AMBER)
    return image.resize((size, size), Image.LANCZOS)


def main() -> None:
    mac = logo(1024, margin=100)
    with tempfile.TemporaryDirectory() as tmp:
        iconset = pathlib.Path(tmp, "kodeline.iconset")
        iconset.mkdir()
        for points in (16, 32, 128, 256, 512):
            mac.resize((points, points), Image.LANCZOS).save(iconset / f"icon_{points}x{points}.png")
            mac.resize((points * 2, points * 2), Image.LANCZOS).save(iconset / f"icon_{points}x{points}@2x.png")
        subprocess.run(["iconutil", "-c", "icns", str(iconset), "-o", str(HERE / "kodeline.icns")], check=True)
    full = logo(512, margin=0)
    full.save(HERE / "kodeline.png")
    full.save(HERE / "kodeline.ico", sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])


if __name__ == "__main__":
    main()
