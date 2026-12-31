"""Build a fact-only vanilla recipe reference from the local Minecraft Java 1.20.1 game jar.
No game code or JSON assets are redistributed; each record is our own formatted factual answer.
Usage: python port120/recipes.py ../mc1201/vanilla.jar
"""
import json
import pathlib
import sys
import zipfile
from collections import Counter

ROOT = pathlib.Path(__file__).resolve().parent
VERSION=sys.argv[3] if len(sys.argv)>3 else "1.20.1"
DEST = pathlib.Path(sys.argv[2]) if len(sys.argv)>2 else ROOT / "src/main/resources/assets/pocket/assistant/vanilla-recipes-1.20.1.tsv"

def label(value):
    return value.removeprefix("minecraft:").replace("_", " ")

with zipfile.ZipFile(sys.argv[1]) as jar:
    names = set(jar.namelist())
    def get(name):
        return json.loads(jar.read(name))
    def tag_values(tag, seen=frozenset()):
        if tag in seen or len(seen) > 8: return []
        file = "data/minecraft/tags/items/" + tag.removeprefix("minecraft:") + ".json"
        if file not in names: return []
        out = []
        for value in get(file).get("values", []):
            if isinstance(value, dict): value = value.get("id", "")
            if not isinstance(value, str): continue
            if value.startswith("#"):
                out.extend(tag_values(value[1:], seen | {tag}))
            elif value.startswith("minecraft:"):
                out.append(label(value))
        return list(dict.fromkeys(out))

    standard = {
        "planks": "wooden plank",
        "wooden_tool_materials": "wooden plank",
        "stone_tool_materials": "cobblestone/blackstone/cobbled deepslate",
        "stone_crafting_materials": "cobblestone/blackstone/cobbled deepslate",
        "wool": "wool (any color)",
    }
    def describe(value):
        if isinstance(value,dict):
            value=("#"+value["tag"]) if "tag" in value else value["item"]
        if isinstance(value, list):
            return " or ".join(describe(v) for v in value)
        if not isinstance(value, str): raise ValueError()
        if not value.startswith("#"):
            if not value.startswith("minecraft:"): raise ValueError()
            return label(value)
        tag = value[1:].removeprefix("minecraft:")
        values = tag_values(value[1:])
        if not values: raise ValueError()
        if tag in standard:
            return standard[tag]
        if len(values) == 1: return values[0]
        if len(values) <= 4: return " or ".join(values)
        return "any item tagged " + tag.replace("_", " ") + " (e.g. " + values[0] + ")"

    simple_types = {"crafting_shaped","crafting_shapeless","smithing_transform","smelting","blasting","smoking","campfire_cooking","stonecutting"}
    def amount(n, name):
        if n == 1: return "1 " + name
        if name == "cobblestone/blackstone/cobbled deepslate":
            return str(n) + " stone materials (cobblestone, blackstone or cobbled deepslate in any mix)"
        if name in {"wooden plank","stick","diamond","iron ingot","copper ingot","gold ingot","netherite ingot","bucket","torch","plank","wheat seed","egg","paper","iron nugget","gold nugget"}:
            return str(n) + " " + name + "s"
        if name in {"wheat","cobblestone","coal","charcoal","stone","glass","redstone","sand","sugar"}:
            return str(n) + " " + name
        return str(n) + " x " + name

    rows=[]
    for name in sorted(names):
        if not name.startswith("data/minecraft/recipes/") or not name.endswith(".json"): continue
        recipe_id = name.removeprefix("data/minecraft/recipes/").removesuffix(".json")
        try:
            recipe = get(name)
            typ = recipe["type"].removeprefix("minecraft:")
            if typ not in simple_types: continue
            result=recipe["result"]
            if isinstance(result,str):
                result={"id":result,"count":recipe.get("count",1)}
            elif isinstance(result,dict):
                result={"id":result["item"], "count":result.get("count",1)}
            else: continue
            item=result["id"].removeprefix("minecraft:")
            if not result["id"].startswith("minecraft:"): continue
            count=int(result.get("count",1))
            if count < 1 or count > 64: continue
            product=amount(count,label(item))
            if typ == "crafting_shaped":
                p=recipe["pattern"]
                if not 1<=len(p)<=3 or not all(1<=len(r)<=3 and len(r)==len(p[0]) for r in p): continue
                keys=recipe["key"]
                counts=Counter(c for row in p for c in row if c != ' ')
                keymap={c: chr(65+i) for i,c in enumerate(counts)}
                labels={c: describe(keys[c]) for c in counts}
                inputs=" + ".join(amount(n,labels[c]) for c,n in counts.items())
                grid=2 if len(p)<=2 and len(p[0])<=2 else 3
                gridname="2x2 inventory crafting grid (or crafting table)" if grid==2 else "3x3 crafting table"
                pattern=[" ".join(keymap.get(c,".") for c in row.ljust(grid)) for row in p]
                while len(pattern)<grid: pattern.append(" ".join("." for _ in range(grid)))
                legend="; ".join(keymap[c]+" = "+labels[c] for c in counts)
                answer=f"Make {product} using {inputs}. In the {gridname}, arrange:\n"+"\n".join(pattern)+"\n"+legend+"; . = empty."
            elif typ == "crafting_shapeless":
                labels=Counter(describe(v) for v in recipe["ingredients"])
                if len(recipe["ingredients"])>9: continue
                inputs=" + ".join(amount(n,description) for description,n in labels.items())
                grid="inventory crafting grid or crafting table" if len(recipe["ingredients"])<=4 else "crafting table"
                answer=f"Make {product} using {inputs} anywhere in the {grid}. The arrangement does not matter."
            elif typ == "smithing_transform":
                template,base,addition=(describe(recipe[key]) for key in ("template","base","addition"))
                answer=f"Upgrade with a smithing table, not a crafting table. Put these in left-to-right slots: 1 {template}, 1 {base}, 1 {addition}. Result: {product}."
            else:
                ingredient=describe(recipe["ingredient"])
                machine={"smelting":"furnace","blasting":"blast furnace","smoking":"smoker","campfire_cooking":"campfire","stonecutting":"stonecutter"}[typ]
                fuel="" if typ in {"campfire_cooking","stonecutting"} else " and fuel"
                answer=f"Use a {machine} with 1 {ingredient}{fuel}. Result: {product}."
            if len(answer)>780: continue
            fields=[item, recipe_id, typ, answer.replace("\n","\\n")]
            if any("\t" in x or "\r" in x for x in fields): continue
            rows.append("\t".join(fields))
        except (KeyError,ValueError,TypeError):
            continue
    DEST.parent.mkdir(parents=True,exist_ok=True)
    DEST.write_text(f"# Formatted factual recipe guide, derived from the local vanilla Java {VERSION} recipe data.\n"+"\n".join(rows)+"\n",encoding="utf-8")
    print(f"Generated {len(rows)} recipe records for {len(set(row.split(chr(9))[0] for row in rows))} distinct outputs.")
