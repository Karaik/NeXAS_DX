"""UTF-8 sources for the isolated process. Only checked-in, relative driver files are used."""
from pathlib import Path

_ROOT = Path(__file__).resolve().parent


def driver_source(name):
    path = _ROOT / name
    if path.suffix != '.js' or not path.is_relative_to(_ROOT) or path.resolve(strict=True) != path:
        raise ValueError(f'Unexpected driver path {name}')
    return path.read_text(encoding='utf-8')


def driver_fragment(name):
    """Keep the original newline between independently testable isolation fragments."""
    return '\n' + driver_source(name)
