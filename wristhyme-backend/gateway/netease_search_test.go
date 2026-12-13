// SPDX-License-Identifier: AGPL-3.0-or-later
// Wristhyme contributors; metadata protocol derived from guohuiyuan/music-lib.
// Packaging modifications: 2026-10-01; offline parameter tests, no network.
package main

import (
    "crypto/aes"
    "encoding/hex"
    "encoding/json"
    "net/url"
    "testing"
)

func TestLimitAndOffset(t *testing.T) {
    for _, size := range []int{10, 20} {
        for _, page := range []int{1, 2, 20} {
            form, err := parametersSize("sample", page, size)
            if err != nil { t.Fatal(err) }
            values, _ := url.ParseQuery(form)
            encrypted, _ := hex.DecodeString(values.Get("eparams"))
            key, _ := hex.DecodeString("7246674226682325323F5E6544673A51")
            block, _ := aes.NewCipher(key)
            raw := make([]byte, len(encrypted))
            for i := 0; i < len(raw); i += aes.BlockSize {
                block.Decrypt(raw[i:i+aes.BlockSize], encrypted[i:i+aes.BlockSize])
            }
            raw = raw[:len(raw)-int(raw[len(raw)-1])]
            var body struct { Params struct { Limit int; Offset int; Query string `json:"s"` } }
            if err := json.Unmarshal(raw, &body); err != nil { t.Fatal(err) }
            if body.Params.Limit != size || body.Params.Offset != (page-1)*size || body.Params.Query != "sample" { t.Fatal(body) }
        }
    }
}

func TestInvalidParameters(t *testing.T) {
    for _, page := range []int{0, 21} {
        if _, err := parameters("sample", page); err == nil { t.Fatal("invalid page accepted") }
    }
    if _, err := parameters("", 1); err == nil { t.Fatal("empty query accepted") }
    if _, err := parametersSize("sample", 1, 60); err == nil { t.Fatal("invalid page size accepted") }
}
