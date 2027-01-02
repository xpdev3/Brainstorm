#!/usr/bin/env python3
"""Checks that everything the manifest names actually exists in the dex.

Why this exists: Prism 1.0.0 shipped with

    <activity android:name=".PrismActivity" />

and a package of ``brainstorm.prism``, while the class was ``brainstorm.prism.android.PrismActivity``.
A leading dot is not a shorthand for "somewhere under my package" — it means "the package attribute,
verbatim" — so the launcher asked for a class that was never in the dex. The app installed, and then
died the moment its icon was tapped, and the widget could not be placed at all.

Nothing in the build could see it. aapt2 compiles the manifest without resolving names, apksigner
only signs, the framework audit only looks at ``android/…`` references, and the dex verifier only
looks inside methods. The two files simply disagreed, and the disagreement is only visible when the
platform tries to instantiate a component.

So: every component name in the manifest is resolved the way the platform resolves it and checked
against the classes the dex defines.

    python3 tools/apk/manifest_check.py --manifest projects/prism/android/AndroidManifest.xml \\
                                        --dex build/apk-prism/dex/classes.dex
"""

import argparse
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import dexref  # noqa: E402  (local module)

ANDROID = "{http://schemas.android.com/apk/res/android}"

# elements that name a class the platform will instantiate
COMPONENTS = ("activity", "activity-alias", "service", "receiver", "provider", "application")

# The framework classes each component kind may sit on, as dex descriptors. The chain is walked
# through the dex itself; once it leaves the dex (AppWidgetProvider and friends live in android.jar)
# the last descriptor we could see has to be one of these.
BASES = {
    "activity": {"Landroid/app/Activity;", "Landroid/app/ListActivity;", "Landroid/app/ExpandableListActivity;"},
    "activity-alias": {"Landroid/app/Activity;"},
    "service": {"Landroid/app/Service;", "Landroid/app/IntentService;"},
    "receiver": {"Landroid/content/BroadcastReceiver;", "Landroid/appwidget/AppWidgetProvider;"},
    "provider": {"Landroid/content/ContentProvider;"},
}


def resolve(package, name):
    """How the platform turns attribute text into a class name."""
    if name.startswith("."):
        return package + name
    if "." not in name:
        return package + "." + name
    return name


def supertypes(dex, descriptor):
    """The superclass chain, walked as far as the dex defines it (nearest first)."""
    chain = []
    current = dex.superclass(descriptor)
    while current and current not in chain:
        chain.append(current)
        current = dex.superclass(current) if dex.class_def(current) else None
    return chain


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--manifest", required=True)
    parser.add_argument("--dex", required=True)
    args = parser.parse_args()

    dex = dexref.Dex(args.dex)
    defined = set(dex.classes())

    tree = ElementTree.parse(args.manifest)
    root = tree.getroot()
    package = root.get("package")
    if not package:
        raise SystemExit("the manifest has no package attribute")

    print("package   : %s" % package)
    print("classes   : %d in the dex" % len(defined))

    problems = []
    checked = 0

    for element in root.iter():
        tag = element.tag.split("}")[-1]
        if tag not in COMPONENTS:
            continue
        name = element.get(ANDROID + "name")
        if not name:
            continue
        if tag == "application":
            # an application class is optional; only check it when it is named explicitly
            if name.startswith(".") or "." not in name:
                name = resolve(package, name)
            descriptor = "L" + name.replace(".", "/") + ";"
            if descriptor not in defined:
                problems.append("application %s: not in the dex" % name)
            continue

        checked += 1
        resolved = resolve(package, name)
        descriptor = "L" + resolved.replace(".", "/") + ";"
        status = "ok" if descriptor in defined else "MISSING"
        print("  %-9s %-52s %s" % (tag, resolved, status))
        if descriptor not in defined:
            problems.append("%s %s: the dex defines no such class\n"
                            "    (the manifest says %r and the package is %r, so this resolves to %r)"
                            % (tag, name, name, package, resolved))
            continue

        bases = BASES.get(tag)
        if bases:
            chain = supertypes(dex, descriptor)
            if not any(link in bases for link in chain):
                problems.append("%s %s: does not extend %s (chain: %s)"
                                % (tag, resolved, " or ".join(sorted(bases)),
                                   " -> ".join(chain) or "nothing"))

    # a launcher entry point that nothing can launch is the same bug wearing a hat
    launcher = []
    for activity in root.iter("activity"):
        for intent_filter in activity.findall("intent-filter"):
            actions = [a.get(ANDROID + "name") for a in intent_filter.findall("action")]
            categories = [c.get(ANDROID + "name") for c in intent_filter.findall("category")]
            if ("android.intent.action.MAIN" in actions
                    and "android.intent.category.LAUNCHER" in categories):
                launcher.append(resolve(package, activity.get(ANDROID + "name")))
    if not launcher:
        problems.append("no activity answers MAIN/LAUNCHER — the app cannot be opened")
    else:
        print("  launcher  %s" % ", ".join(launcher))

    if problems:
        print("\nFAIL")
        for problem in problems:
            print("  " + problem)
        return 1

    print("\nmanifest: %d components, all present in the dex" % checked)
    return 0


if __name__ == "__main__":
    sys.exit(main())
