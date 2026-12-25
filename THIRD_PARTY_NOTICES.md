# Third-party software

Orca-Android is distributed under the GNU Affero General Public License v3.0 (see
`LICENSE`). It combines the components below. The app shows this file under
More > About > Open-source licences.

How to read the tables: the licence column is an SPDX identifier. `UNCONFIRMED` means the licence
was not checked against the component's own files; the text after it says why. Entries without that
mark were checked against the component's licence file (at the pinned tag or commit, or in the
`src-orca` checkout) or its own metadata (Maven POM, `stage_python.py`). License texts ship with the sources
(the `src-orca` submodule and the archives downloaded by `android/deps`, `android/openscad`,
`android/obn` and `android/scripts/stage_python.py`).

## Slicing core

| Component | Version / commit | License | Upstream |
|---|---|---|---|
| OrcaSlicer (libslic3r, profiles, translations) | commit `2aeb1488bdeb945a970c207009a85175e2d02718` (2.6.0-dev), used with `android/patches/src-orca/*.patch` | AGPL-3.0 (`src-orca/LICENSE.txt`) | https://github.com/OrcaSlicer/OrcaSlicer |
| ... derived from Bambu Studio, PrusaSlicer, SuperSlicer and Slic3r | as in OrcaSlicer | AGPL-3.0 (`LICENSE` / `LICENSE.txt` of each upstream repository) | https://github.com/bambulab/BambuStudio |
| open-bamboo-networking (Bambu LAN/cloud networking agent, linked into the native library, with 4 patches from `android/obn`) | v2.2.0, commit `5e6a359c71a0c07476f5d372bf7ad0f2b43efe94` | AGPL-3.0 (as stated in `android/obn/obn.cmake`; the licence file itself is fetched at build time) | https://github.com/ClusterM/open-bamboo-networking |
| ... libcurl, vendored by open-bamboo-networking | `curl-8_11_1` (`OBN_CURL_GIT_TAG` in obn at the pinned commit) | curl (`COPYING`) | https://curl.se |

## Bundled data

| Component | Version / commit | License | Upstream |
|---|---|---|---|
| Printer, filament and process profiles, printer images, shapes, calibration and handy models (`src-orca/resources`, packed into the assets) | same commit as OrcaSlicer | AGPL-3.0 as part of OrcaSlicer; per-file licence of third-party content (vendor printer images; the `handy_models` 3DBenchy, Stanford Bunny, Voron Design Cube, calicat, ksr_fdmtest) UNCONFIRMED (the packed directories hold no licence or credits file; the only licence files under `resources` are for `web/include/ace` and `web/include/swiper`, which are not packed) | https://github.com/OrcaSlicer/OrcaSlicer |
| Build plate decal images (`assets/plate_decals`) | rendered at 4x from the OrcaSlicer commit above | AGPL-3.0 (`src-orca/LICENSE.txt`; each PNG is a 4x rendering of `src-orca/resources/images/bbl_bed_<type>_<side>.svg`, `pct_left` of `orca_bed_pct_left.svg`) | https://github.com/OrcaSlicer/OrcaSlicer |
| Liberation fonts (OpenSCAD text()) | 2.00.1 | OFL-1.1 (`Liberation-2.00.1/LICENSE`) | https://github.com/liberationfonts/liberation-fonts |
| OpenSCAD MCAD library | submodule of the pinned OpenSCAD commit | LGPL-2.1 (`MCAD/lgpl-2.1.txt`; some files allow more permissive terms) | https://github.com/openscad/MCAD |
| Bundled machine learning models | none | not applicable | |

## Modelling and scripting runtime

| Component | Version / commit | License | Upstream |
|---|---|---|---|
| OpenSCAD (libopenscad, with this project's bridge in `android/openscad`) | commit `c0ac8289f1c9db6f70891da5df3b4085b7eaf8b6` | GPL-2.0-or-later with a CGAL linking exception (`COPYING`, source file headers) | https://github.com/openscad/openscad |
| ... manifold (OpenSCAD submodule) | pinned by the OpenSCAD commit | Apache-2.0 (`LICENSE` at the pinned submodule commit) | https://github.com/elalish/manifold |
| ... Clipper2 (OpenSCAD submodule) | pinned by the OpenSCAD commit | BSL-1.0 (`LICENSE` at the pinned submodule commit) | https://github.com/AngusJohnson/Clipper2 |
| utf8proc | 2.10.0 | MIT (`LICENSE.md`; the Unicode data it embeds carries the Unicode licence) | https://github.com/JuliaStrings/utf8proc |
| double-conversion | 3.3.1 | BSD-3-Clause (`LICENSE`) | https://github.com/google/double-conversion |
| libzip | 1.11.4 | BSD-3-Clause (`LICENSE`) | https://github.com/nih-at/libzip |
| libxml2 | 2.14.6 | MIT (`Copyright`) | https://github.com/GNOME/libxml2 |
| HarfBuzz | 11.5.1 | HPND-UC (`COPYING` calls it the "Old MIT" licence; some files in subdirectories have their own `COPYING`) | https://github.com/harfbuzz/harfbuzz |
| Fontconfig | 2.17.1 | HPND-sell-variant (`COPYING`; some files MIT) | https://gitlab.freedesktop.org/fontconfig/fontconfig |
| CPython (staged for the plugin runtime) | 3.12.12 | PSF-2.0 (`LICENSE` at tag v3.12.12; the file also lists the older CNRI/BeOpen terms and 0BSD for documentation code) | https://www.python.org |
| Chaquopy CPython target builds (the Android builds of CPython and its libraries fetched from Maven Central by `android/scripts/stage_python.py`) | 3.12.12-0 | MIT (as stated in `stage_python.py`); the bundled libraries keep their own licences: libssl and libcrypto are OpenSSL 3.0.18 (Apache-2.0, version read from the binary, `LICENSE.txt` at tag openssl-3.0.18), libsqlite3 is SQLite 3.50.4 (public domain, sqlite.org/copyright.html) | https://github.com/chaquo/chaquopy |

## Native libraries (built by `android/deps`)

| Component | Version | License | Upstream |
|---|---|---|---|
| Boost | 1.84.0 | BSL-1.0 (`LICENSE_1_0.txt`) | https://github.com/boostorg/boost |
| oneTBB | 2021.5.0 | Apache-2.0 (`LICENSE.txt`) | https://github.com/oneapi-src/oneTBB |
| CGAL | 5.6.3 | GPL-3.0-or-later / LGPL-3.0-or-later chosen per file (`Installation/LICENSE`, `LICENSE.GPL`, `LICENSE.LGPL`; some files BSL-1.0, CORE and OpenNL are LGPL) | https://github.com/CGAL/cgal |
| GMP | 6.2.1 | LGPL-3.0-or-later or GPL-2.0-or-later, at your option (`README`, `gmp-h.in` in the 6.2.1 tarball) | https://gmplib.org |
| MPFR | 4.2.2 | LGPL-3.0-or-later (`COPYING.LESSER`, `README`) | https://www.mpfr.org |
| Eigen | 5.0.1 | MPL-2.0 (`COPYING.MPL2`) | https://gitlab.com/libeigen/eigen |
| Open CASCADE Technology | 8.0.1 | LGPL-2.1-only with the Open CASCADE exception 1.0 (`LICENSE_LGPL_21.txt`, `OCCT_LGPL_EXCEPTION.txt`) | https://github.com/Open-Cascade-SAS/OCCT |
| OpenCV | 4.6.0 | Apache-2.0 (`LICENSE`) | https://github.com/opencv/opencv |
| OpenVDB (fork by tamasmeszaros) | commit `a68fd58d0e2b85f01adeb8b13d7555183ab10aa5` | MPL-2.0 (`LICENSE`) | https://github.com/tamasmeszaros/openvdb |
| OpenEXR / Imath | 2.5.5 | BSD-3-Clause (`LICENSE.md`) | https://github.com/AcademySoftwareFoundation/openexr |
| c-blosc (fork by tamasmeszaros) | branch `v1.17.0_tm` | BSD-3-Clause (`LICENSES/BLOSC.txt`) | https://github.com/tamasmeszaros/c-blosc |
| Assimp | 5.4.3, or 5.3.1 when CMake is older than 3.22 (`src-orca/deps/Assimp/Assimp.cmake`) | BSD-3-Clause (`LICENSE`, identical in both) | https://github.com/assimp/assimp |
| Draco | 1.5.7 | Apache-2.0 (`LICENSE`) | https://github.com/google/draco |
| OpenSSL | 3.5.9 | Apache-2.0 (`LICENSE.txt`) | https://github.com/openssl/openssl |
| FreeType | 2.12.1 | FTL or GPL-2.0-only, your choice (`LICENSE.TXT`, `docs/FTL.TXT`, `docs/GPLv2.TXT`) | https://freetype.org |
| libpng | 1.6.35 | Libpng (the older libpng licence; the 1.6.35 `LICENSE` covers 1.0.7 to 1.6.35, not libpng-2.0) | https://github.com/glennrp/libpng |
| libjpeg-turbo | 3.0.1 | IJG / BSD-3-Clause / Zlib (`LICENSE.md`) | https://github.com/libjpeg-turbo/libjpeg-turbo |
| zlib | 1.2.13 | Zlib (`LICENSE`) | https://github.com/madler/zlib |
| Expat (`src-orca/deps_src/expat`) | in tree | MIT (`COPYING`) | https://github.com/libexpat/libexpat |
| Qhull | 8.0.2 | Qhull license (`COPYING.txt`) | https://github.com/qhull/qhull |
| cereal | 1.3.0 | BSD-3-Clause (`LICENSE`) | https://github.com/USCiLab/cereal |
| NLopt | 2.5.0 | LGPL-2.1-or-later for the combined library (the `luksan` code), MIT for the rest (`COPYING`) | https://github.com/stevengj/nlopt |
| libnoise (fork by SoftFever) | 1.0 | LGPL-2.1-or-later (source file headers; the fork has no licence file) | https://github.com/SoftFever/Orca-deps-libnoise |
| SolveSpaceLib (fork by JacobStoren) | commit `4d8704523e4bf212fadf5189f92484244f670fea` | GPL-3.0 (`LICENSE`; README: "distributed under the terms of the GPL3 license"; no "or later" is stated anywhere) | https://github.com/JacobStoren/SolveSpaceLib |

## Sources vendored in OrcaSlicer (`src-orca/deps_src`)

All are in the pinned OrcaSlicer commit. Version is the one in tree (none is tagged there).

| Component | License | Upstream |
|---|---|---|
| admesh | GPL-2.0-or-later (header of `admesh/stl.h`) | https://github.com/admesh/admesh |
| Anti-Grain Geometry (`agg/copying`) | Modified BSD (BSD-3-Clause-like, version 2.4 terms) | http://antigrain.com |
| ankerl::unordered_dense | MIT (SPDX header of `unordered_dense.h`) | https://github.com/martinus/unordered_dense |
| Clipper2 | BSL-1.0 (header of `clipper.h`) | https://github.com/AngusJohnson/Clipper2 |
| earcut.hpp (`earcut/LICENSE`) | ISC | https://github.com/mapbox/earcut.hpp |
| fast_float | MIT (header of `fast_float.h`; no other licence in the vendored copy) | https://github.com/fastfloat/fast_float |
| GLU libtess | SGI-B-2.0 (header of `src/dict.c`) | https://github.com/ValveSoftware/GLU-libtess-legacy |
| libigl | MPL-2.0 (source file headers) | https://github.com/libigl/libigl |
| libnest2d (`libnest2d/LICENSE.txt`) | LGPL-3.0 | https://github.com/tamasmeszaros/libnest2d |
| MCUT (`mcut/LICENSE.txt`, `LICENSE.GPL.txt`) | GPL-3.0 (offered as GPL or commercial; used under the GPL) | https://github.com/cutdigital/mcut |
| miniz (`miniz/LICENSE`) | MIT | https://github.com/richgel999/miniz |
| NanoSVG | Zlib (header of `nanosvg.h`; OrcaSlicer vendors the SoftFever fork) | https://github.com/memononen/nanosvg |
| nlohmann/json | MIT (header of `json.hpp`) | https://github.com/nlohmann/json |
| QOI | MIT (`qoi.h`) | https://github.com/phoboslab/qoi |
| semver | MIT (header of `semver.c`) | https://github.com/h2non/semver.c |
| Shiny | MIT (header of `Shiny.h`) | https://sourceforge.net/projects/shinyprofiler |
| stb_dxt | BSD-2-Clause (header of `stb_dxt.h`; this is Yann Collet's modified copy, not the stb original) | https://github.com/nothings/stb |
| Qhull (copy in `deps_src/qhull`) | Qhull license (`qhull/COPYING.txt`) | https://github.com/qhull/qhull |

## Android app (Gradle dependencies in the APK)

| Component | Version | License | Upstream |
|---|---|---|---|
| Jetpack Compose (BOM), Material 3, material-icons-extended | BOM 2026.09.00 | Apache-2.0 (Maven POM of the BOM, material3, material-icons-extended) | https://developer.android.com/jetpack/androidx |
| AndroidX core-ktx | 1.19.1 | Apache-2.0 (Maven POM) | https://developer.android.com/jetpack/androidx |
| AndroidX activity-compose | 1.13.0 | Apache-2.0 (Maven POM) | https://developer.android.com/jetpack/androidx |
| AndroidX lifecycle (viewmodel-compose, runtime-compose) | 2.11.0 | Apache-2.0 (Maven POM) | https://developer.android.com/jetpack/androidx |
| kotlinx.coroutines (Android) | 1.11.0 | Apache-2.0 (Maven POM) | https://github.com/Kotlin/kotlinx.coroutines |
| Kotlin standard library | Gradle plugin version | Apache-2.0 (Maven POM) | https://github.com/JetBrains/kotlin |
| XZ for Java | 1.10 | 0BSD (Maven POM and `COPYING` at tag v1.10) | https://tukaani.org/xz/java.html |

AndroidX Test and JUnit 4 are used for tests only and are not part of the APK.

## Trademarks

"OrcaSlicer" and printer brand names belong to their respective owners. This project is an
unofficial port and is not affiliated with or endorsed by the OrcaSlicer project, SoftFever or any
printer manufacturer.
