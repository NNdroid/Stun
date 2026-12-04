#include <stdio.h>
#include <string.h>
#include "hev-quic-sniff.h"
#include "hev-quic-flow.h"

static int test_v1_header(void)
{
    uint8_t p[64] = {0xc0,0,0,0,1,4,1,2,3,4,0,0,25};
    HevQuicInitialHeader h;
    int r = hev_quic_sniff_parse_initial(p, sizeof(p), &h);
    return r == 1 && h.version == HEV_QUIC_VERSION_1 &&
           h.dcid_len == 4 && h.scid_len == 0 && h.pn_offset == 13 ? 0 : 1;
}

static int test_v2_initial_type(void)
{
    uint8_t p[64] = {0xd0,0x6b,0x33,0x43,0xcf,0,0,0,25};
    HevQuicInitialHeader h;
    return hev_quic_sniff_parse_initial(p, sizeof(p), &h) == 1 &&
           h.version == HEV_QUIC_VERSION_2 ? 0 : 1;
}

static int test_non_initial_bypass(void)
{
    uint8_t p[64] = {0xd1,0,0,0,1,0,0,0,25};
    HevQuicInitialHeader h;
    return hev_quic_sniff_parse_initial(p, sizeof(p), &h) == 0 ? 0 : 1;
}

static int test_crypto_reassembly(void)
{
    HevQuicCryptoBuffer b = {0};
    const uint8_t tail[] = {0x03,0x00,0x00,0x00,0x00};
    const uint8_t head[] = {0x01,0x00,0x00};
    const uint8_t *hello;
    size_t hello_len;
    if (hev_quic_sniff_crypto_insert(&b, 3, tail, sizeof(tail)) < 0)
        return 1;
    if (b.contiguous != 0 || hev_quic_sniff_client_hello(&b, &hello, &hello_len) != 0)
        return 1;
    if (hev_quic_sniff_crypto_insert(&b, 0, head, sizeof(head)) < 0)
        return 1;
    if (hev_quic_sniff_client_hello(&b, &hello, &hello_len) != 1 ||
        hello_len != 7 || hello[0] != 1)
        return 1;
    return 0;
}

static int test_conflicting_overlap(void)
{
    HevQuicCryptoBuffer b = {0};
    const uint8_t a[] = {1,2,3};
    const uint8_t conflict[] = {9};
    if (hev_quic_sniff_crypto_insert(&b, 0, a, sizeof(a)) < 0)
        return 1;
    return hev_quic_sniff_crypto_insert(&b, 1, conflict, sizeof(conflict)) < 0 ? 0 : 1;
}


static int test_raw_client_hello_sni(void)
{
    static const uint8_t hello[] = {
        0x01,0x00,0x00,0x3f, 0x03,0x03,
        0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,
        0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,
        0x00, 0x00,0x02,0x13,0x01, 0x01,0x00, 0x00,0x14,
        0x00,0x00,0x00,0x10,0x00,0x0e,0x00,0x00,0x0b,
        'e','x','a','m','p','l','e','.','c','o','m'
    };
    HevQuicCryptoBuffer b = {0};
    char domain[256] = {0};
    if (hev_quic_sniff_crypto_insert(&b, 0, hello, sizeof(hello)) < 0)
        return 1;
    if (hev_quic_sniff_extract_domain(&b, domain, sizeof(domain)) != 1)
        return 1;
    if (strcmp(domain, "example.com") != 0)
        return 1;

    return 0;
}


static int test_initial_keys_rfc9001(void)
{
    static const uint8_t dcid[8] = {
        0x83,0x94,0xc8,0xf0,0x3e,0x51,0x57,0x08
    };
    static const uint8_t expected_key[16] = {
        0x1f,0x36,0x96,0x13,0xdd,0x76,0xd5,0x46,
        0x77,0x30,0xef,0xcb,0xe3,0xb1,0xa2,0x2d
    };
    static const uint8_t expected_iv[12] = {
        0xfa,0x04,0x4b,0x2f,0x42,0xa3,0xfd,0x3b,0x46,0xfb,0x25,0x5c
    };
    static const uint8_t expected_hp[16] = {
        0x9f,0x50,0x44,0x9e,0x04,0xa0,0xe8,0x10,
        0x28,0x3a,0x1e,0x99,0x33,0xad,0xed,0xd2
    };
    HevQuicInitialKeys keys;
    if (hev_quic_sniff_derive_initial_keys(HEV_QUIC_VERSION_1,
            dcid, sizeof(dcid), &keys) < 0)
        return 1;
    return memcmp(keys.key, expected_key, sizeof(expected_key)) ||
           memcmp(keys.iv, expected_iv, sizeof(expected_iv)) ||
           memcmp(keys.hp, expected_hp, sizeof(expected_hp));
}


static int test_flow_manager_non_quic_passthrough(void)
{
    HevQuicFlowManager manager;
    HevQuicFlowKey key = {0};
    HevQuicFlow *flow = NULL;
    const uint8_t packet[] = {0x40,0x01,0x02,0x03};
    HevQuicFlowState state;
    hev_quic_flow_manager_init(&manager);
    state = hev_quic_flow_process_client(&manager, &key, packet,
                                         sizeof(packet), 100, &flow);
    if (state != HEV_QUIC_FLOW_PASS || flow != NULL || manager.count != 0) {
        hev_quic_flow_manager_destroy(&manager);
        return 1;
    }
    hev_quic_flow_manager_destroy(&manager);
    return 0;
}


static int test_flow_short_header_and_peer_cid(void)
{
    HevQuicFlowManager manager = {0};
    HevQuicFlow flow = {0};
    HevQuicFlow *found = NULL;
    HevQuicFlowKey key = {0};
    const uint8_t client_packet[22] = {0x40,0x11,0x22,0x33,0x44,0x01};
    const uint8_t peer_packet[22] = {0x40,0xaa,0xbb,0xcc,0xdd,0x02};
    flow.key = key;
    flow.state = HEV_QUIC_FLOW_MATCHED;
    flow.client_scid_len = 4;
    flow.client_scid[0] = 0xaa;
    flow.client_scid[1] = 0xbb;
    flow.client_scid[2] = 0xcc;
    flow.client_scid[3] = 0xdd;
    flow.peer_scid_len = 4;
    flow.peer_scid[0] = 0x11;
    flow.peer_scid[1] = 0x22;
    flow.peer_scid[2] = 0x33;
    flow.peer_scid[3] = 0x44;
    manager.head = &flow;
    manager.count = 1;

    if (hev_quic_flow_process_client(&manager, &key, client_packet,
            sizeof(client_packet), 100, &found) != HEV_QUIC_FLOW_MATCHED ||
        found != &flow)
        return 1;
    found = hev_quic_flow_observe_peer(&manager, peer_packet,
                                       sizeof(peer_packet), 101);
    return found == &flow ? 0 : 1;
}

static int test_flow_pending_timeout(void)
{
    HevQuicFlowManager manager = {0};
    HevQuicFlow flow = {0};
    flow.state = HEV_QUIC_FLOW_PENDING;
    flow.created_at = 100;
    manager.head = &flow;
    manager.count = 1;
    if (hev_quic_flow_manager_expire(&manager, 100 +
            HEV_QUIC_FLOW_PENDING_TIMEOUT_MS - 1) != 0)
        return 1;
    if (hev_quic_flow_manager_expire(&manager, 100 +
            HEV_QUIC_FLOW_PENDING_TIMEOUT_MS) != 1)
        return 1;
    return flow.state == HEV_QUIC_FLOW_BYPASS ? 0 : 1;
}


static int hex_value(char c)
{
    if (c >= '0' && c <= '9')
        return c - '0';
    if (c >= 'a' && c <= 'f')
        return c - 'a' + 10;
    if (c >= 'A' && c <= 'F')
        return c - 'A' + 10;
    return -1;
}

static int decode_hex(const char *hex, uint8_t *out, size_t cap, size_t *out_len)
{
    size_t n = strlen(hex), i;
    if ((n & 1) || n / 2 > cap)
        return -1;
    for (i = 0; i < n; i += 2) {
        int hi = hex_value(hex[i]), lo = hex_value(hex[i + 1]);
        if (hi < 0 || lo < 0)
            return -1;
        out[i / 2] = (uint8_t)((hi << 4) | lo);
    }
    *out_len = n / 2;
    return 0;
}

static int test_rfc9001_client_initial_decrypt(void)
{
    static const char packet_hex[] =
        "c000000001088394c8f03e5157080000449e7b9aec34d1b1c98dd7689fb8ec11"
        "d242b123dc9bd8bab936b47d92ec356c0bab7df5976d27cd449f63300099f399"
        "1c260ec4c60d17b31f8429157bb35a1282a643a8d2262cad67500cadb8e7378c"
        "8eb7539ec4d4905fed1bee1fc8aafba17c750e2c7ace01e6005f80fcb7df6212"
        "30c83711b39343fa028cea7f7fb5ff89eac2308249a02252155e2347b63d58c5"
        "457afd84d05dfffdb20392844ae812154682e9cf012f9021a6f0be17ddd0c208"
        "4dce25ff9b06cde535d0f920a2db1bf362c23e596d11a4f5a6cf3948838a3aec"
        "4e15daf8500a6ef69ec4e3feb6b1d98e610ac8b7ec3faf6ad760b7bad1db4ba3"
        "485e8a94dc250ae3fdb41ed15fb6a8e5eba0fc3dd60bc8e30c5c4287e53805db"
        "059ae0648db2f64264ed5e39be2e20d82df566da8dd5998ccabdae053060ae6c"
        "7b4378e846d29f37ed7b4ea9ec5d82e7961b7f25a9323851f681d582363aa5f8"
        "9937f5a67258bf63ad6f1a0b1d96dbd4faddfcefc5266ba6611722395c906556"
        "be52afe3f565636ad1b17d508b73d8743eeb524be22b3dcbc2c7468d54119c74"
        "68449a13d8e3b95811a198f3491de3e7fe942b330407abf82a4ed7c1b311663a"
        "c69890f4157015853d91e923037c227a33cdd5ec281ca3f79c44546b9d90ca00"
        "f064c99e3dd97911d39fe9c5d0b23a229a234cb36186c4819e8b9c5927726632"
        "291d6a418211cc2962e20fe47feb3edf330f2c603a9d48c0fcb5699dbfe58964"
        "25c5bac4aee82e57a85aaf4e2513e4f05796b07ba2ee47d80506f8d2c25e50fd"
        "14de71e6c418559302f939b0e1abd576f279c4b2e0feb85c1f28ff18f58891ff"
        "ef132eef2fa09346aee33c28eb130ff28f5b766953334113211996d20011a198"
        "e3fc433f9f2541010ae17c1bf202580f6047472fb36857fe843b19f5984009dd"
        "c324044e847a4f4a0ab34f719595de37252d6235365e9b84392b061085349d73"
        "203a4a13e96f5432ec0fd4a1ee65accdd5e3904df54c1da510b0ff20dcc0c77f"
        "cb2c0e0eb605cb0504db87632cf3d8b4dae6e705769d1de354270123cb11450e"
        "fc60ac47683d7b8d0f811365565fd98c4c8eb936bcab8d069fc33bd801b03ade"
        "a2e1fbc5aa463d08ca19896d2bf59a071b851e6c239052172f296bfb5e724047"
        "90a2181014f3b94a4e97d117b438130368cc39dbb2d198065ae3986547926cd2"
        "162f40a29f0c3c8745c0f50fba3852e566d44575c29d39a03f0cda721984b6f4"
        "40591f355e12d439ff150aab7613499dbd49adabc8676eef023b15b65bfc5ca0"
        "6948109f23f350db82123535eb8a7433bdabcb909271a6ecbcb58b936a88cd4e"
        "8f2e6ff5800175f113253d8fa9ca8885c2f552e657dc603f252e1a8e308f76f0"
        "be79e2fb8f5d5fbbe2e30ecadd220723c8c0aea8078cdfcb3868263ff8f09400"
        "54da48781893a7e49ad5aff4af300cd804a6b6279ab3ff3afb64491c85194aab"
        "760d58a606654f9f4400e8b38591356fbf6425aca26dc85244259ff2b19c41b9"
        "f96f3ca9ec1dde434da7d2d392b905ddf3d1f9af93d1af5950bd493f5aa731b4"
        "056df31bd267b6b90a079831aaf579be0a39013137aac6d404f518cfd4684064"
        "7e78bfe706ca4cf5e9c5453e9f7cfd2b8b4c8d169a44e55c88d4a9a7f9474241"
        "e221af44860018ab0856972e194cd934";
    uint8_t packet[1200], plaintext[1200];
    size_t packet_len = 0, plaintext_len = 0;
    uint64_t packet_number = 0;
    HevQuicInitialHeader header;
    HevQuicCryptoBuffer crypto = {0};
    char domain[256] = {0};

    if (decode_hex(packet_hex, packet, sizeof(packet), &packet_len) < 0 ||
        packet_len != 1200)
        return 1;
    if (hev_quic_sniff_decrypt_initial(packet, packet_len, 0, 0,
            plaintext, sizeof(plaintext), &plaintext_len,
            &packet_number, &header) != 1)
        return 1;
    if (packet_number != 2 || plaintext_len != 1162 ||
        header.packet_end != packet_len)
        return 1;

    /* Flipping the protected reserved-bit position must be rejected after
     * Header Protection removal, before accepting the packet payload. */
    packet[0] ^= 0x04;
    if (hev_quic_sniff_decrypt_initial(packet, packet_len, 0, 0,
            plaintext, sizeof(plaintext), &plaintext_len,
            &packet_number, &header) != -1)
        return 1;

    /* Restore the RFC 9001 vector before validating CRYPTO and the SNI. */
    packet[0] ^= 0x04;
    if (hev_quic_sniff_decrypt_initial(packet, packet_len, 0, 0,
            plaintext, sizeof(plaintext), &plaintext_len,
            &packet_number, &header) != 1)
        return 1;
    if (hev_quic_sniff_parse_frames(plaintext, plaintext_len, &crypto) != 1)
        return 1;
    if (hev_quic_sniff_extract_domain(&crypto, domain, sizeof(domain)) != 1)
        return 1;
    return strcmp(domain, "example.com") == 0 ? 0 : 1;
}


static int test_retry_does_not_replace_peer_cid(void)
{
    HevQuicFlowManager manager = {0};
    HevQuicFlow flow = {0};
    uint8_t retry[] = {
        0xf0,0x00,0x00,0x00,0x01, 4,0xaa,0xbb,0xcc,0xdd,
        4,0x55,0x66,0x77,0x88
    };
    HevQuicFlow *found;
    flow.state = HEV_QUIC_FLOW_MATCHED;
    flow.client_scid_len = 4;
    memcpy(flow.client_scid, retry + 6, 4);
    flow.peer_scid_len = 4;
    flow.peer_scid[0] = 0x11;
    flow.peer_scid[1] = 0x22;
    flow.peer_scid[2] = 0x33;
    flow.peer_scid[3] = 0x44;
    manager.head = &flow;
    manager.count = 1;

    found = hev_quic_flow_observe_peer(&manager, retry, sizeof(retry), 200);
    if (found != &flow)
        return 1;
    return memcmp(flow.peer_scid, "\x11\x22\x33\x44", 4) == 0 ? 0 : 1;
}


static int test_pending_flow_buffers_zero_rtt(void)
{
    HevQuicFlowManager manager = {0};
    HevQuicFlow flow = {0};
    HevQuicFlow *found = NULL;
    HevQuicFlowKey key = {0};
    const uint8_t packet[] = {
        0xd0,0x00,0x00,0x00,0x01, 4,0x01,0x02,0x03,0x04, 0
    };
    flow.key = key;
    flow.state = HEV_QUIC_FLOW_PENDING;
    flow.dcid_len = 4;
    memcpy(flow.dcid, packet + 6, 4);
    flow.client_scid_len = 4;
    flow.client_scid[0] = 5;
    flow.client_scid[1] = 6;
    flow.client_scid[2] = 7;
    flow.client_scid[3] = 8;
    manager.head = &flow;
    manager.count = 1;
    return hev_quic_flow_process_client(&manager, &key, packet,
            sizeof(packet), 300, &found) == HEV_QUIC_FLOW_PENDING &&
            found == &flow && flow.last_seen == 300 ? 0 : 1;
}

static int test_version_negotiation_peer_mapping(void)
{
    HevQuicFlowManager manager = {0};
    HevQuicFlow flow = {0};
    uint8_t packet[] = {
        0x80,0,0,0,0, 4,0xaa,0xbb,0xcc,0xdd, 4,0x55,0x66,0x77,0x88,
        0,0,0,1
    };
    HevQuicFlow *found;
    flow.state = HEV_QUIC_FLOW_MATCHED;
    flow.client_scid_len = 4;
    memcpy(flow.client_scid, packet + 6, 4);
    flow.peer_scid_len = 4;
    flow.peer_scid[0] = 0x11;
    flow.peer_scid[1] = 0x22;
    flow.peer_scid[2] = 0x33;
    flow.peer_scid[3] = 0x44;
    manager.head = &flow;
    manager.count = 1;
    found = hev_quic_flow_observe_peer(&manager, packet, sizeof(packet), 400);
    if (found != &flow)
        return 1;
    return memcmp(flow.peer_scid, "\x11\x22\x33\x44", 4) == 0 ? 0 : 1;
}



int main(void)
{
    if (test_v1_header() || test_v2_initial_type() || test_non_initial_bypass() ||
        test_crypto_reassembly() || test_conflicting_overlap() ||
        test_raw_client_hello_sni() || test_initial_keys_rfc9001() ||
        test_flow_manager_non_quic_passthrough() ||
        test_flow_short_header_and_peer_cid() || test_flow_pending_timeout() ||
        test_retry_does_not_replace_peer_cid() ||
        test_pending_flow_buffers_zero_rtt() ||
        test_version_negotiation_peer_mapping() ||
        test_rfc9001_client_initial_decrypt()) {
        fprintf(stderr, "QUIC parser/reassembly tests failed\n");
        return 1;
    }
    puts("QUIC parser/reassembly tests passed");
    return 0;
}
