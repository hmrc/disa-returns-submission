/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.disareturnssubmission.connectors

import com.github.tomakehurst.wiremock.client.WireMock
import com.github.tomakehurst.wiremock.client.WireMock.*
import org.apache.pekko.stream.scaladsl.Source
import org.apache.pekko.util.ByteString
import play.api.http.HeaderNames.AUTHORIZATION
import play.api.http.Status.*
import play.api.test.Helpers.await
import uk.gov.hmrc.disareturnssubmission.BaseIntegrationSpec
import uk.gov.hmrc.disareturnssubmission.config.AppConfig
import uk.gov.hmrc.http.UpstreamErrorResponse

import scala.jdk.CollectionConverters.*
import scala.concurrent.Future

class NpsConnectorISpec extends BaseIntegrationSpec {

  private val connector                   = inject[NpsConnector]
  private val npsPath                     = s"/disa/$testZReference/obligations/monthly"
  private val npsBearerToken              = "nps-stub-token"
  private val payload                     = """{"obligations":[{"accountIdentifier":"ACC123"}],"timestamp":"2026-01-01T00:00:00Z"}"""
  val appConfig: AppConfig                = mock[AppConfig]
  private def body: Source[ByteString, ?] = Source.single(ByteString(payload))

  private def send(): Future[Unit] = connector.sendSubmission(testZReference, body)

  private def failureOf(): UpstreamErrorResponse = {
    val error = await(send().failed)
    error shouldBe a[UpstreamErrorResponse]
    error.asInstanceOf[UpstreamErrorResponse]
  }

  private def stubNps(status: Int, responseBody: String = ""): Unit =
    stubFor(post(urlEqualTo(npsPath)).willReturn(aResponse().withStatus(status).withBody(responseBody)))

  private def npsRequests = findAll(postRequestedFor(urlEqualTo(npsPath))).asScala.toSeq

  "NpsConnector.sendSubmission" should {

    "complete on 204 and send the streamed body unchanged" in {
      stubNps(NO_CONTENT)

      await(send()) shouldBe (())

      verify(1, postRequestedFor(urlEqualTo(npsPath)).withRequestBody(equalTo(payload)))
    }

    "send the authorisation, originator and financial institution headers" in {
      stubNps(NO_CONTENT)
      await(send())

      verify(
        1,
        postRequestedFor(urlEqualTo(npsPath))
          .withHeader(AUTHORIZATION, equalTo(s"Bearer $npsBearerToken"))
          .withHeader("gov-uk-originator-id", equalTo("disa-returns-submission"))
          .withHeader("managingFinancialInstitutionReference", equalTo(testZReference))
      )
    }


    Seq(
      (
        "400 with several failures",
        BAD_REQUEST,
        """{"failures":[{"code":"400.2","reason":"HTTP message not readable"},{"code":"400.1","reason":"Constraint violation: Invalid/Missing input parameter: <parameter>"}]}""",
        Seq("400.2", "400.1"),
        1
      ),
      (
        "422 with a business failure",
        UNPROCESSABLE_ENTITY,
        """{"failures":[{"code":"70029","reason":"ISA Closure Reason must be populated for ISA type with closure date."}]}""",
        Seq("70029"),
        1
      ),
      (
        "403 with a single code and reason",
        FORBIDDEN,
        """{"code":"403.2","reason":"Forbidden"}""",
        Seq("403.2"),
        1
      ),
      (
        "503 with the HIP envelope",
        SERVICE_UNAVAILABLE,
        """{"origin":"HIP","response":{"failures":[{"type":"string","reason":"bad"}]}}""",
        Seq("string"),
        4
      )
    ).foreach { (description, status, responseBody, codes, expectedRetries) =>
      s"fail with $description, including the NPS failure codes, without retrying" in {
        stubNps(status, responseBody)

        val error = failureOf()

        error.statusCode shouldBe status
        codes.foreach(code => error.message should include(code))
        npsRequests.size shouldBe expectedRetries
      }
    }
  }
}
