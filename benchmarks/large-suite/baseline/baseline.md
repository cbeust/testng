# TestNG #3656 baseline

Local commit at measurement: `00f3c1a4736007e7c826b9e510c64275f5aa1135`. JDK: `JAVA_VERSION="25.0.5.1"` (IMPLEMENTOR="Eclipse Adoptium"). OS: Microsoft Windows NT 10.0.19045.0. CPU: `AMD Ryzen 7 4800H with Radeon Graphics`.
RAM: 15.36 GiB; available before run: 3.15 GiB. Heap limit: 2g. Reports: True. Repetitions: 3.

All invocations passed; each cell below is the median across repeats. Ranges and individual measurements are in raw.csv.

| Tests | Workload | Method entries | Total ms | Total range ms | To context start ms | Context to first ms | Invocation window ms | After last ms | Peak heap MiB | Peak process MiB | Reports MiB |
|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 100 | data | 1 | 567.1 | 555.2–594.8 | 234.8 | 43.8 | 53.3 | 244.7 | 34.1 | 98.5 | 0.3 |
| 100 | factory | 100 | 556.2 | 555.5–564.0 | 264.6 | 33.6 | 53.0 | 205.8 | 48.1 | 108.3 | 0.3 |
| 100 | plain | 1 | 511.8 | 488.4–521.8 | 213.2 | 37.3 | 49.7 | 205.8 | 33.1 | 94.3 | 0.3 |
| 1,000 | data | 1 | 1009.6 | 982.2–1061.6 | 253.5 | 46.7 | 180.8 | 544.6 | 55.1 | 146.0 | 2.3 |
| 1,000 | factory | 1000 | 1302.9 | 1272.9–1316.6 | 410.6 | 60.7 | 249.6 | 563.9 | 112.3 | 233.2 | 2.0 |
| 1,000 | plain | 1 | 998.7 | 965.2–1006.4 | 233.4 | 43.7 | 228.9 | 481.0 | 55.5 | 140.8 | 2.0 |
| 10,000 | data | 1 | 2888.5 | 2689.6–2964.5 | 238.1 | 50.5 | 504.0 | 2078.6 | 156.1 | 293.0 | 22.3 |
| 10,000 | factory | 10000 | 3762.2 | 3517.0–3914.1 | 1085.4 | 161.4 | 622.0 | 1805.1 | 223.1 | 438.7 | 19.4 |
| 10,000 | plain | 1 | 2655.7 | 2513.6–3064.0 | 244.9 | 45.4 | 576.5 | 1789.0 | 155.0 | 293.7 | 18.7 |
| 100,000 | data | 1 | 12598.5 | 11544.9–12632.2 | 257.7 | 46.0 | 1446.4 | 10772.9 | 575.1 | 891.4 | 223.3 |
| 100,000 | factory | 100000 | 15435.3 | 15180.9–16049.4 | 3097.0 | 530.8 | 2130.4 | 9631.9 | 879.6 | 1024.6 | 194.1 |
| 100,000 | plain | 1 | 10758.3 | 10757.4–11798.4 | 239.7 | 40.9 | 1862.0 | 8638.0 | 577.6 | 977.0 | 186.8 |

The local commit shown above was recorded during measurement and may differ from the published commit. The benchmark source and TestNG jar SHA-256 values in environment.json identify the measured files.

To context start includes TestNG setup and discovery; it is not a pure discovery measurement. Context to first includes test setup. After last invocation includes report generation. Peak values are sampled and can miss brief spikes. These are local baseline results, not a cross-machine performance claim.
