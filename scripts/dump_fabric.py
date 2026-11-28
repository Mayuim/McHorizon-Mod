import os, subprocess, zipfile
from pathlib import Path
want = ["net/fabricmc/fabric/api/renderer/v1/model/FabricBlockStateModel", "net/fabricmc/fabric/api/renderer/v1/mesh/QuadEmitter",
        "net/fabricmc/fabric/api/renderer/v1/mesh/QuadTransform", "net/fabricmc/fabric/api/renderer/v1/mesh/QuadView",
        "net/fabricmc/fabric/api/client/model/loading/v1/ModelLoadingPlugin$Context", "net/fabricmc/fabric/api/client/model/loading/v1/ModelModifier$AfterBakeBlock",
        "net/fabricmc/fabric/api/client/model/loading/v1/ModelModifier$AfterBakeBlock$Context", "net/fabricmc/fabric/api/client/model/loading/v1/ModelLoadingPlugin",
        "net/fabricmc/fabric/api/renderer/v1/model/WrapperBlockStateModel", "net/fabricmc/fabric/api/client/model/loading/v1/wrapper/WrapperBlockStateModel"]
for dp, _, fs in os.walk(Path.home() / ".gradle"):
    for f in fs:
        if not f.endswith(".jar") or "sources" in f: continue
        p = Path(dp) / f
        try: names = zipfile.ZipFile(p).namelist()
        except Exception: continue
        for w in want:
            if w + ".class" in names:
                print("=====", w, "in", f)
                print(subprocess.run(["javap", "-p", "-cp", str(p), w.replace("/", ".")], capture_output=True, text=True).stdout)
for dp, _, fs in os.walk(Path.home() / ".gradle"):
    for f in fs:
        if f.endswith(".jar") and "minecraft" in f and "sources" not in f:
            p = Path(dp) / f
            try:
                if "net/minecraft/client/renderer/block/model/BlockStateModel.class" in zipfile.ZipFile(p).namelist():
                    print(subprocess.run(["javap", "-p", "-cp", str(p), "net.minecraft.client.renderer.block.model.BlockStateModel"], capture_output=True, text=True).stdout)
                    break
            except Exception: pass
