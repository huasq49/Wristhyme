package cn.tolike.watchmusic
import org.junit.Test
import org.junit.Assert.*
import okhttp3.HttpUrl.Companion.toHttpUrl
class AdminIdentityTest {
 @Test fun signedTokenShape(){assertTrue(DeviceIdentity.valid("a".repeat(32)+"."+"b".repeat(64)))}
 @Test fun rejectsMalformed(){listOf("","a".repeat(32),"x".repeat(32)+"."+"a".repeat(64),"a".repeat(32)+"."+"b".repeat(64)+"\n").forEach{assertFalse(DeviceIdentity.valid(it))}}
 @Test fun officialApi(){assertTrue(DeviceIdentity.official("https://wristhyme.tolike.cn/api/media?key=123".toHttpUrl()))}
 @Test fun noExternalHeaders(){assertFalse(DeviceIdentity.official("https://example.com/api/media".toHttpUrl()))}
 @Test fun noHttpHeaders(){assertFalse(DeviceIdentity.official("http://wristhyme.tolike.cn/api/media".toHttpUrl()))}
 @Test fun noAdminHeaders(){assertFalse(DeviceIdentity.official("https://wristhyme.tolike.cn/admin".toHttpUrl()))}
 @Test fun noPortHeaders(){assertFalse(DeviceIdentity.official("https://wristhyme.tolike.cn:8443/api/media".toHttpUrl()))}
 @Test fun noCredentialsHeaders(){assertFalse(DeviceIdentity.official("https://x:y@wristhyme.tolike.cn/api/media".toHttpUrl()))}
 @Test fun selectedSourceStable(){val rows=listOf(AdminSource("custom_cloud","云","netease",""),AdminSource("qq","QQ","qq",""));assertEquals("qq",AdminCatalog.select("qq",rows))}
 @Test fun disabledSourceRemoved(){val rows=listOf(AdminSource("qq","重命名","qq",""));assertEquals("qq",AdminCatalog.select("disabled",rows))}
 @Test fun emptyCatalogIsEmpty(){assertEquals("",AdminCatalog.select("qq",emptyList()))}
 @Test fun customIdNotBackend(){val row=AdminSource("custom_cloud","云","netease","a".repeat(16));assertEquals("custom_cloud",AdminCatalog.select("",listOf(row)))}
}