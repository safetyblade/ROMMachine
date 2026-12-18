#!/usr/bin/env python3
"""Apply pinned ARMSX3 audio gain and Android compilation memory bounds."""
import pathlib
import subprocess
import sys

PIN = "d396f0b6b8372789e6423a4f4d242cab4c5135eb"
REL = "rpcs3/Emu/Audio/Oboe/OboeBackend.cpp"


def apply(root):
    revision = subprocess.check_output(["git", "-C", str(root), "rev-parse", "HEAD"], text=True).strip()
    if revision != PIN:
        raise ValueError("ARMSX3 source pin mismatch")
    path = root / REL
    source = path.read_text()
    replacements = [
        ("#include <algorithm>", "#include <algorithm>\n#include <atomic>"),
        ('LOG_CHANNEL(Oboe, "Oboe");', '''LOG_CHANNEL(Oboe, "Oboe");

namespace {
std::atomic<int> cartdeck_gain_percent{0};
}

extern "C" __attribute__((visibility("default"), used))
void _armsx3_cartdeckSetAudioGain(int percent)
{
    cartdeck_gain_percent.store(std::clamp(percent, 0, 100), std::memory_order_relaxed);
}'''),
        ("OboeBackend::onAudioReady(oboe::AudioStream* /*stream*/,", "OboeBackend::onAudioReady(oboe::AudioStream* stream,"),
        ('''\treturn oboe::DataCallbackResult::Continue;
}

void OboeBackend::onErrorAfterClose''', '''\t// Scale the output only, including underrun padding. Never modify guest samples or the held sample.
\tconst int gain = cartdeck_gain_percent.load(std::memory_order_relaxed);
\tif (gain != 100 && stream)
\t{
\t\tconst auto count = static_cast<size_t>(num_frames) * stream->getChannelCount();
\t\tif (stream->getFormat() == oboe::AudioFormat::Float)
\t\t{
\t\t\tauto* samples = static_cast<float*>(audio_data);
\t\t\tfor (size_t i = 0; i < count; ++i)
\t\t\t\tsamples[i] *= gain / 100.0f;
\t\t}
\t\telse if (stream->getFormat() == oboe::AudioFormat::I16)
\t\t{
\t\t\tauto* samples = static_cast<int16_t*>(audio_data);
\t\t\tfor (size_t i = 0; i < count; ++i)
\t\t\t\tsamples[i] = static_cast<int16_t>(static_cast<int32_t>(samples[i]) * gain / 100);
\t\t}
\t}
\treturn oboe::DataCallbackResult::Continue;
}

void OboeBackend::onErrorAfterClose'''),
    ]
    for old, new in replacements:
        if source.count(old) != 1:
            raise ValueError("Unexpected ARMSX3 audio patch anchor: " + old[:80])
        source = source.replace(old, new, 1)
    path.write_text(source)
    subprocess.run(["git", "-C", str(root), "diff", "--check", "--", REL], check=True)

    # The pinned core defaults to every hardware thread for PPU/SPU LLVM compilation.
    # Bound parallel compiler allocations on Android without changing desktop cfg or user files.
    memory_path = root / "rpcs3/Emu/system_utils.cpp"
    memory_source = memory_path.read_text()
    include = "#include <charconv>"
    if memory_source.count(include) != 1:
        raise ValueError("Unexpected ARMSX3 memory patch include")
    memory_source = memory_source.replace(include, include + "\n#include <atomic>\n#include <fstream>\n#include <sstream>", 1)
    old = "\t\tconst u32 thread_count = max_threads > 0 ? std::min(max_threads, hw_threads) : hw_threads;\n\t\treturn thread_count;"
    new = "\t\tconst u32 thread_count = max_threads > 0 ? std::min(max_threads, hw_threads) : hw_threads;\n#ifdef __ANDROID__\n\t\t// Bound concurrent LLVM jobs on phones. Unknown memory is conservative.\n\t\tunsigned long long total_kib = 0;\n\t\tunsigned long long available_kib = 0;\n\t\tstd::ifstream meminfo(\"/proc/meminfo\");\n\t\tstd::string line;\n\t\twhile (std::getline(meminfo, line))\n\t\t{\n\t\t\tstd::istringstream fields(line);\n\t\t\tstd::string key;\n\t\t\tunsigned long long value = 0;\n\t\t\tif (!(fields >> key >> value))\n\t\t\t\tcontinue;\n\t\t\tif (key == \"MemTotal:\") total_kib = value;\n\t\t\tif (key == \"MemAvailable:\") available_kib = value;\n\t\t\tif (total_kib && available_kib) break;\n\t\t}\n\t\tconst u32 limit = total_kib >= 8ull * 1024 * 1024 &&\n\t\t\tavailable_kib >= 4ull * 1024 * 1024 ? 2u : 1u;\n\t\tconst u32 effective = std::max(1u, std::min(thread_count, limit));\n\t\tstatic std::atomic<u32> last_limit{0};\n\t\tif (last_limit.exchange(effective) != effective)\n\t\t\tsys_log.notice(\"CARTDECK ARMSX3 memory-safe compile limit: %u\", effective);\n\t\treturn effective;\n#else\n\t\treturn thread_count;\n#endif"
    if memory_source.count(old) != 1:
        raise ValueError("Unexpected ARMSX3 LLVM worker-count anchor")
    memory_path.write_text(memory_source.replace(old, new, 1))
    subprocess.run(["git", "-C", str(root), "diff", "--check", "--", "rpcs3/Emu/system_utils.cpp"], check=True)


if __name__ == "__main__":
    apply(pathlib.Path(sys.argv[1]))
