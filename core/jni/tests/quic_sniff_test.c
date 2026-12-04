#include <stdio.h>
#include <string.h>
#include "hev-quic-sniff.h"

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
    uint8_t p[64] = {0xc1,0,0,0,1,0,0,0,25};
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

int main(void)
{
    if (test_v1_header() || test_v2_initial_type() || test_non_initial_bypass() ||
        test_crypto_reassembly() || test_conflicting_overlap() ||
        test_raw_client_hello_sni()) {
        fprintf(stderr, "QUIC parser/reassembly tests failed\n");
        return 1;
    }
    puts("QUIC parser/reassembly tests passed");
    return 0;
}
