// Wristhyme contributors; existing authors retain their copyrights.
// SPDX-License-Identifier: AGPL-3.0-or-later
// Source: Wristhyme backend metadata helper; Packaging modifications: 2026-10-01.
// Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
// SPDX-License-Identifier: AGPL-3.0-or-later
// Same metadata search protocol as vendor/music-lib/netease, without entitlement filtering.
// Only public catalogue metadata: no player URL, cookies, login, or permission override.
package main

import (
 "bytes"
 "crypto/aes"
 "encoding/hex"
 "encoding/json"
 "fmt"
 "io"
 "net/http"
 "net/url"
 "os"
 "strings"
 "time"
)

type input struct { Query string `json:"query"`; Page int `json:"page"`; PageSize int `json:"page_size"` }
func parameters(q string, page int) (string, error) { return parametersSize(q,page,20) }
func parametersSize(q string, page int, size int) (string, error) {
 if size!=10 && size!=20 { return "",fmt.Errorf("invalid page size") }
 if len([]rune(q))<1 || len([]rune(q))>100 || page<1 || page>20 { return "", fmt.Errorf("invalid search parameters") }
 payload:=map[string]interface{}{"method":"POST","url":"http://music.163.com/api/cloudsearch/pc","params":map[string]interface{}{"s":q,"type":1,"offset":(page-1)*size,"limit":size}}
 raw,err:=json.Marshal(payload); if err!=nil{return "",err}
 key,_:=hex.DecodeString("7246674226682325323F5E6544673A51")
 block,err:=aes.NewCipher(key);if err!=nil{return "",err}
 padding:=aes.BlockSize-len(raw)%aes.BlockSize
 raw=append(raw,bytes.Repeat([]byte{byte(padding)},padding)...)
 encrypted:=make([]byte,len(raw))
 for i:=0;i<len(raw);i+=aes.BlockSize{block.Encrypt(encrypted[i:i+aes.BlockSize],raw[i:i+aes.BlockSize])}
 return url.Values{"eparams":{strings.ToUpper(hex.EncodeToString(encrypted))}}.Encode(),nil
}
func run() error {
 var in input
 if err:=json.NewDecoder(io.LimitReader(os.Stdin,4096)).Decode(&in);err!=nil{return fmt.Errorf("invalid input")}
 if in.PageSize==0 { in.PageSize=20 };form,err:=parametersSize(in.Query,in.Page,in.PageSize);if err!=nil{return err}
 req,err:=http.NewRequest("POST","https://music.163.com/api/linux/forward",strings.NewReader(form));if err!=nil{return err}
 req.Header.Set("Content-Type","application/x-www-form-urlencoded")
 req.Header.Set("Referer","https://music.163.com/")
 req.Header.Set("User-Agent","Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/126.0.0.0 Safari/537.36")
 client:=&http.Client{Timeout:10*time.Second,CheckRedirect:func(req *http.Request,via []*http.Request)error{return http.ErrUseLastResponse}}
 resp,err:=client.Do(req);if err!=nil{return fmt.Errorf("catalogue request failed")};defer resp.Body.Close()
 if resp.StatusCode!=200{return fmt.Errorf("catalogue HTTP %d",resp.StatusCode)}
 body,err:=io.ReadAll(io.LimitReader(resp.Body,2*1024*1024+1));if err!=nil{return fmt.Errorf("catalogue read failed")}
 if len(body)>2*1024*1024 || !json.Valid(body){return fmt.Errorf("invalid catalogue response")}
 _,err=os.Stdout.Write(body);return err
}
func main(){if err:=run();err!=nil{fmt.Fprintln(os.Stderr,err);os.Exit(1)}}
