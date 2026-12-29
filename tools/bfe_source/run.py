"""Specialized BFE asset tools. The normal Neko build still uses Invoke-ModPipeline.ps1.

  python -B tools/bfe_source/run.py trio sprites
  python -B tools/bfe_source/run.py leviathan verify_actions
  python -B tools/bfe_source/run.py dialogue coverage
"""
import argparse
import runpy
import sys

_PILOT_TOOLS = ("sprites", "media", "actions", "verify_actions")
GROUPS = {
    "trio": _PILOT_TOOLS,
    "second": _PILOT_TOOLS,
    "leviathan": _PILOT_TOOLS,
    "dialogue": ("voices", "coverage", "check_voices", "ren"),
}


def resolve(group, tool):
    if tool not in GROUPS.get(group, ()):
        raise ValueError(f"Unknown BFE command {group} {tool}")
    package = "dialogue" if group == "dialogue" else "pilots." + group
    return package + "." + tool


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    groups = parser.add_subparsers(dest="group", required=True)
    for name, commands in GROUPS.items():
        group = groups.add_parser(name)
        group.add_argument("tool", choices=commands)
        group.add_argument("arguments", nargs=argparse.REMAINDER)
    options = parser.parse_args()
    module = resolve(options.group, options.tool)
    sys.argv = [module, *options.arguments]
    runpy.run_module(module, run_name="__main__", alter_sys=True)


if __name__ == "__main__":
    main()
