#!/usr/bin/env python3
"""Apply a bounded, transient CARTDECK gain at the pinned ARMSX3 Oboe output."""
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


if __name__ == "__main__":
    apply(pathlib.Path(sys.argv[1]))
