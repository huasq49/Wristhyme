package cn.tolike.watchmusic
import org.junit.Assert.*
import org.junit.Test
class ResumePolicyTest {
 @Test fun validRange() { assertEquals(ResumePolicy.Decision.APPEND,ResumePolicy.decide(100,"\"v1\"",206,"\"v1\"","bytes 100-199/200",100,200)) }
 @Test fun ignoredRangeRestarts() { assertEquals(ResumePolicy.Decision.RESTART,ResumePolicy.decide(100,"\"v1\"",200,"\"v1\"",null,200,200)) }
 @Test fun changedEntityRejected() { assertEquals(ResumePolicy.Decision.REJECT,ResumePolicy.decide(100,"\"v1\"",206,"\"v2\"","bytes 100-199/200",100,200)) }
 @Test fun wrongOffsetRejected() { assertEquals(ResumePolicy.Decision.REJECT,ResumePolicy.decide(100,"\"v1\"",206,"\"v1\"","bytes 0-199/200",200,200)) }
 @Test fun noValidatorRejected() { assertEquals(ResumePolicy.Decision.REJECT,ResumePolicy.decide(100,null,206,null,"bytes 100-199/200",100,200)) }
 @Test fun range416NotAssumedComplete() { assertEquals(ResumePolicy.Decision.REJECT,ResumePolicy.decide(200,"\"v1\"",416,"\"v1\"","bytes */200",0,200)) }
}