#include <stdio.h>
#include <string.h>
#include "hev-quic-sniff.h"
#include "hev-quic-flow.h"

static int test_v1_header(void)
{
    uint8_t p[64] = {0xc0,0,0,0,1,4,1,2,3,4,0,0,0,25};
    HevQuicInitialHeader h;
    int r = hev_quic_sniff_parse_initial(p, sizeof(p), &h);
    return r == 1 && h.version == HEV_QUIC_VERSION_1 &&
           h.dcid_len == 4 && h.scid_len == 0 && h.pn_offset == 14 ? 0 : 1;
}

static int test_v2_initial_type(void)
{
    uint8_t p[64] = {0xd0,0x6b,0x33,0x43,0xcf,0,0,0,0,25};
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
    return strcmp(domain, "example.com") == 0 ? 0 : 1;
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
    const uint8_t client_packet[] = {0x40,0x11,0x22,0x33,0x44,0x01};
    const uint8_t peer_packet[] = {0x40,0xaa,0xbb,0xcc,0xdd,0x02};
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

int main(void)
{
    if (test_v1_header() || test_v2_initial_type() || test_non_initial_bypass() ||
        test_crypto_reassembly() || test_conflicting_overlap() ||
        test_raw_client_hello_sni() || test_initial_keys_rfc9001() ||
        test_flow_manager_non_quic_passthrough() ||
        test_flow_short_header_and_peer_cid() || test_flow_pending_timeout()) {
        fprintf(stderr, "QUIC parser/reassembly tests failed\n");
        return 1;
    }
    puts("QUIC parser/reassembly tests passed");
    return 0;
}
