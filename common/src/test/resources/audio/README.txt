synthetic-tone.opus.ogg is a generated 440 Hz sine wave, not a third-party recording.
Dedicated to the public domain under CC0-1.0; see LICENSES/CC0-1.0.txt.

Generated with FFmpeg (libopus) for the audio parsing/decoding unit tests:

ffmpeg -f lavfi -i "sine=frequency=440:sample_rate=48000:duration=0.12" -ac 1 -c:a libopus -b:a 24k -map_metadata -1 synthetic-tone.opus.ogg

FFmpeg is only needed to regenerate the fixture, not to build or run the tests.
