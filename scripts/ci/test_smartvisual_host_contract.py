"""Compile and execute the patched portable shader dispatch contract."""
import pathlib
import subprocess
import sys
import tempfile

root = pathlib.Path(sys.argv[1]) / "libretrodroid/src/main/cpp"
source = r'''
#include "shadermanager.h"
#include <cassert>
#include <string>
using M = libretrodroid::ShaderManager;
int main() {
    auto original = M::getShader({M::Type::SHADER_DEFAULT, {}});
    for (int mode = 0; mode <= 19; ++mode) {
        for (int strength = 1; strength <= 3; ++strength) {
            auto effect = M::getShader({M::Type::SHADER_AUTHENTIC_DISPLAY,
                {{"CARTDECK_MODE", std::to_string(mode)}, {"CARTDECK_STRENGTH", std::to_string(strength)}}});
            assert(effect.passes.size() == 1 && effect.linearTexture);
            assert(effect.passes[0].fragment.find("#define CARTDECK_MODE " + std::to_string(mode)) == 0);
            assert(effect.passes[0].fragment.find("#define CARTDECK_STRENGTH " + std::to_string(strength)) != std::string::npos);
            assert(effect != original);
        }
    }
    assert(M::getShader({M::Type::SHADER_AUTHENTIC_DISPLAY, {}}) == original);
    assert(M::getShader({M::Type::SHADER_AUTHENTIC_DISPLAY,
        {{"CARTDECK_MODE", "20"}, {"CARTDECK_STRENGTH", "2"}}}) == original);
    assert(M::getShader({M::Type::SHADER_AUTHENTIC_DISPLAY,
        {{"CARTDECK_MODE", "0"}, {"CARTDECK_STRENGTH", "99"}}}) == original);
    assert(M::getShader({M::Type::SHADER_CRT, {}}) != original);
    assert(M::getShader({M::Type::SHADER_LCD, {}}) != original);
}
'''
with tempfile.TemporaryDirectory() as tmp:
    test = pathlib.Path(tmp) / "contract.cpp"
    binary = pathlib.Path(tmp) / "contract"
    test.write_text(source)
    subprocess.run(["c++", "-std=c++17", "-include", "algorithm", "-I", str(root),
                    str(test), str(root / "shadermanager.cpp"), "-o", str(binary)], check=True)
    subprocess.run([str(binary)], check=True)
print("SmartVisual native shader dispatch contract PASS (not GPU output verification)")
