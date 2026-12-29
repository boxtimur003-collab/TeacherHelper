// Host bridge for the exact native threshold implementation used by NativeCore.
#include "../../app/src/main/cpp/search.hpp"
#include <fstream>
#include <iostream>
#include <iterator>

int main(int argc, char** argv) {
    if (argc != 5) return 1;
    const int w = std::stoi(argv[1]), h = std::stoi(argv[2]);
    if (w <= 0 || h <= 0 || 1LL * w * h > 8'000'000) return 2;
    std::ifstream in(argv[3], std::ios::binary);
    std::vector<uint8_t> pixels((std::istreambuf_iterator<char>(in)), {});
    if (pixels.size() != static_cast<size_t>(w) * h) return 3;
    auto binary = teacher::binarize(pixels.data(), w, h);
    std::ofstream out(argv[4], std::ios::binary);
    out.write(reinterpret_cast<const char*>(binary.data()), binary.size());
    return out ? 0 : 4;
}
