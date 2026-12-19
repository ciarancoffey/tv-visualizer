cmake_minimum_required(VERSION 3.22)
project(tvviz CXX C)

set(CMAKE_CXX_STANDARD 17)

# AGP's Debug variant leaves the release flags empty (-O0). projectM's expression
# evaluator runs on the CPU every frame, so always optimise.
add_compile_options(-O3)
add_compile_definitions(NDEBUG)

# projectM: static, vendored projectm-eval, playlist library on, nothing else.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(ENABLE_SYSTEM_PROJECTM_EVAL OFF CACHE BOOL "" FORCE)
set(ENABLE_SYSTEM_GLM OFF CACHE BOOL "" FORCE)
set(ENABLE_PLAYLIST ON CACHE BOOL "" FORCE)
set(ENABLE_INSTALL OFF CACHE BOOL "" FORCE)
set(ENABLE_SDL_UI OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(BUILD_DOCS OFF CACHE BOOL "" FORCE)
# projectM's version.h reads the *top-level* project version, which is ours.
set(CMAKE_PROJECT_VERSION 4.1.8)
set(CMAKE_PROJECT_VERSION_MAJOR 4)
set(CMAKE_PROJECT_VERSION_MINOR 1)
set(CMAKE_PROJECT_VERSION_PATCH 8)
# Use projectm-eval's pre-generated parser instead of regenerating it into the submodule.
set(CMAKE_DISABLE_FIND_PACKAGE_FLEX ON)
set(CMAKE_DISABLE_FIND_PACKAGE_BISON ON)
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/projectm projectm EXCLUDE_FROM_ALL)

add_library(tvviz SHARED tvviz.cpp)
target_link_libraries(tvviz PRIVATE libprojectM::projectM libprojectM::playlist GLESv3 EGL log android)
