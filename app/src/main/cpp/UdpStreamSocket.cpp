#include "UdpStreamSocket.hpp"
#include "OboePlaybackEngine.hpp"

#include <arpa/inet.h>
#include <cstring>
#include <netinet/in.h>
#include <sys/socket.h>
#include <unistd.h>

namespace syncwave {

UdpStreamSocket::UdpStreamSocket(LockFreeRingBuffer& ring) noexcept
    : ring_(ring) {}

UdpStreamSocket::~UdpStreamSocket() {
    stop();
}

bool UdpStreamSocket::start(uint16_t bindPort, bool isAnchor) noexcept {
    stop();
    port_ = bindPort;
    isAnchor_.store(isAnchor, std::memory_order_release);
    encoder_.reset();

    sockFd_ = ::socket(AF_INET, SOCK_DGRAM, 0);
    if (sockFd_ < 0) {
        return false;
    }

    int reuse = 1;
    ::setsockopt(sockFd_, SOL_SOCKET, SO_REUSEADDR, &reuse, sizeof(reuse));

    int rcvBuf = 131072;
    ::setsockopt(sockFd_, SOL_SOCKET, SO_RCVBUF, &rcvBuf, sizeof(rcvBuf));

    struct timeval tv{};
    tv.tv_sec = 0;
    tv.tv_usec = 200000; // 200ms poll timeout for clean thread exit
    ::setsockopt(sockFd_, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof(tv));

    sockaddr_in addr{};
    addr.sin_family = AF_INET;
    addr.sin_addr.s_addr = INADDR_ANY;
    addr.sin_port = htons(bindPort);

    if (::bind(sockFd_, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) < 0) {
        ::close(sockFd_);
        sockFd_ = -1;
        return false;
    }

    running_.store(true, std::memory_order_release);
    rxThread_ = std::thread(&UdpStreamSocket::rxLoop, this);
    return true;
}

void UdpStreamSocket::stop() noexcept {
    running_.store(false, std::memory_order_release);
    if (sockFd_ >= 0) {
        ::shutdown(sockFd_, SHUT_RDWR);
        ::close(sockFd_);
        sockFd_ = -1;
    }
    if (rxThread_.joinable()) {
        rxThread_.join();
    }
}

void UdpStreamSocket::setPeerTargets(const std::vector<uint32_t>& ipv4NetworkOrder) noexcept {
    std::lock_guard<std::mutex> lock(peersMutex_);
    peerIpv4s_ = ipv4NetworkOrder;
}

void UdpStreamSocket::setRelaySource(uint32_t activeDjIpv4NetOrder, uint32_t activeStreamId) noexcept {
    activeDjIpv4_.store(activeDjIpv4NetOrder, std::memory_order_release);
    activeStreamId_.store(activeStreamId, std::memory_order_release);
}

void UdpStreamSocket::setExpectedStreamId(uint32_t streamId) noexcept {
    activeStreamId_.store(streamId, std::memory_order_release);
}

bool UdpStreamSocket::sendAudioFrame(
    const int16_t* pcmStereo,
    uint32_t streamId,
    uint32_t frameSeq,
    int64_t captureTsAnchorMs,
    uint8_t flags,
    uint32_t targetIpv4NetOrder
) noexcept {
    if (sockFd_ < 0) return false;

    UdpAudioPacket pkt{};
    encoder_.encodePacket(pcmStereo, streamId, frameSeq, captureTsAnchorMs, flags, pkt);
    latestPeakRms_.store(pkt.peakRms, std::memory_order_release);

    sockaddr_in dst{};
    dst.sin_family = AF_INET;
    dst.sin_port = htons(port_);

    if (targetIpv4NetOrder != 0) {
        dst.sin_addr.s_addr = targetIpv4NetOrder;
        return ::sendto(sockFd_, &pkt, sizeof(pkt), 0, reinterpret_cast<sockaddr*>(&dst), sizeof(dst)) > 0;
    }

    std::lock_guard<std::mutex> lock(peersMutex_);
    bool ok = true;
    for (uint32_t ip : peerIpv4s_) {
        dst.sin_addr.s_addr = ip;
        if (::sendto(sockFd_, &pkt, sizeof(pkt), 0, reinterpret_cast<sockaddr*>(&dst), sizeof(dst)) < 0) {
            ok = false;
        }
    }
    return ok;
}

void UdpStreamSocket::rxLoop() noexcept {
    uint8_t rxBuf[1200];
    int16_t decodedPcm[kFrameStereoSamples * 2];

    while (running_.load(std::memory_order_acquire)) {
        sockaddr_in src{};
        socklen_t srcLen = sizeof(src);
        const ssize_t n = ::recvfrom(
            sockFd_, rxBuf, sizeof(rxBuf), 0,
            reinterpret_cast<sockaddr*>(&src), &srcLen
        );
        if (n <= 0) continue;

        if (n == sizeof(UdpPingPacket)) {
            auto* ping = reinterpret_cast<UdpPingPacket*>(rxBuf);
            if (ping->magic == kMagicSw && (ping->verCodec & 0x0F) == kCodecPingPong && ping->flags == 0x10) {
                ping->flags = 0x11;
                ping->t2Ms = OboePlaybackEngine::bootTimeMs();
                ping->t3Ms = OboePlaybackEngine::bootTimeMs();
                ::sendto(sockFd_, ping, sizeof(UdpPingPacket), 0, reinterpret_cast<sockaddr*>(&src), srcLen);
            }
            continue;
        }

        if (n == sizeof(UdpAudioPacket)) {
            const auto* pkt = reinterpret_cast<const UdpAudioPacket*>(rxBuf);
            if (pkt->magic != kMagicSw) continue;

            const uint32_t expectedStream = activeStreamId_.load(std::memory_order_acquire);
            if (expectedStream != 0 && pkt->streamId != expectedStream) {
                continue; // Drop stale-DJ packet during transition (TRD-DJ-02)
            }

            if (isAnchor_.load(std::memory_order_acquire)) {
                const uint32_t djIp = activeDjIpv4_.load(std::memory_order_acquire);
                if (djIp == 0 || src.sin_addr.s_addr != djIp) {
                    continue; // Spoof / stale DJ guard
                }
                // Zero-decode C++ relay to all other connected listeners
                std::lock_guard<std::mutex> lock(peersMutex_);
                sockaddr_in dst{};
                dst.sin_family = AF_INET;
                dst.sin_port = htons(port_);
                for (uint32_t peerIp : peerIpv4s_) {
                    if (peerIp != djIp) {
                        dst.sin_addr.s_addr = peerIp;
                        ::sendto(sockFd_, rxBuf, sizeof(UdpAudioPacket), 0,
                                 reinterpret_cast<sockaddr*>(&dst), sizeof(dst));
                    }
                }
            }

            latestPeakRms_.store(pkt->peakRms, std::memory_order_release);
            if ((pkt->flags & kFlagSilence) == 0) {
                const size_t frames = ImaAdpcmCodec::decodePacket(*pkt, decodedPcm);
                if (frames > 0) {
                    ring_.push(decodedPcm, frames * 2, pkt->captureTsHostMs);
                }
            }
        }
    }
}

} // namespace syncwave
