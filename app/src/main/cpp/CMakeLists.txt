cmake_minimum_required(VERSION 3.22.1)
project("duovpn")

add_library(
    duovpn
    SHARED
    duo_vpn_core.c
)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(
    duovpn
    ${log-lib}
    ${android-lib}
)
