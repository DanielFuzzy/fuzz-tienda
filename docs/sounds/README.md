# The sounds of the shop

`frontend/public/sounds/*.mp3` are mixed from single hits of
[Big Rusty Drums](https://github.com/sfzinstruments/karoryfer.big-rusty-drums) by Karoryfer Samples, version
`f07ce00df34a46b6b08375be56fe116cf15782bc`, in the public domain (CC0 1.0).

| Sound      | Made from                                                                 |
| ---------- | ------------------------------------------------------------------------- |
| `beat`     | `kick_24/kick`, `snare_14/center`, `hihat_14/cl`, in a pattern of our own |
| `lid`      | The same bass drum, slower, and a soft hit of the snare                   |
| `latch`    | The same hi-hat, faster and very short                                    |
| `pick-up`  | `crash_17/mallet` and `crash_17/brush`                                    |
| `put-back` | `crash_17/brush`, cut off, and the bass drum                              |

To mix them again, convert the hits named in `mix.py` to WAV with 44.1 kHz, with `__` instead of `/` in their names
(`crash_17__brush__oh__cr_b_vl2_rr1.wav`). Then, with NumPy and SciPy installed and `out` being an existing folder:

```sh
python3 -I mix.py hits out
ffmpeg -i out/beat.wav -codec:a libmp3lame -b:a 112k beat.mp3   # 96k for the others
```
