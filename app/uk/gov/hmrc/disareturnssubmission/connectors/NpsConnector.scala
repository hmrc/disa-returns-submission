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

import com.typesafe.config.Config
import org.apache.pekko.actor.ActorSystem
import org.apache.pekko.stream.scaladsl.Source
import org.apache.pekko.util.ByteString
import play.api.http.HeaderNames.AUTHORIZATION
import play.api.http.MimeTypes.JSON
import play.api.http.Status.NO_CONTENT
import play.api.libs.json.Json
import play.api.libs.ws.*
import uk.gov.hmrc.disareturnssubmission.config.AppConfig
import uk.gov.hmrc.disareturnssubmission.models.errors.NpsErrorResponse
import uk.gov.hmrc.disareturnssubmission.utils.CorrelationIdGenerator
import uk.gov.hmrc.http.HttpReads.Implicits.readRaw
import uk.gov.hmrc.http.client.HttpClientV2
import uk.gov.hmrc.http.*

import javax.inject.*
import scala.concurrent.*

@Singleton
class NpsConnector @Inject() (
  httpClient: HttpClientV2,
  appConfig: AppConfig,
  correlationIdGenerator: CorrelationIdGenerator,
  override val configuration: Config,
  override val actorSystem: ActorSystem
)(implicit ec: ExecutionContext)
    extends BaseConnector {
  private implicit val jsonBodyWritable: BodyWritable[Source[ByteString, ?]] =
    BodyWritable(SourceBody(_), JSON)

  def sendDeclaration(zReference: String, nilReturn: Boolean): Future[Unit] =
    retryFor[Unit](s"[NpsConnector][sendDeclaration] send NPS declaration for zReference [$zReference]")(
      retryCondition
    ) {
      httpClient
        .post(url"${appConfig.npsMonthlyReturnSubmissionService}/disa/$zReference/obligations/monthly/declarations")(
          HeaderCarrier()
        )
        .setHeader(AUTHORIZATION -> s"Bearer ${appConfig.npsMonthlyReturnBearerToken}")
        .withBody(Json.obj("nilReturn" -> nilReturn))
        .execute[HttpResponse]
        .flatMap { response =>
          if (response.status == NO_CONTENT) {
            Future.unit
          } else {
            Future.failed(
              UpstreamErrorResponse(s"NPS declaration returned status [${response.status}]", response.status)
            )
          }
        }
    }

  def sendSubmission(zReference: String, body: Source[ByteString, ?]): Future[Unit] =
    retryFor[Unit](s"[NpsConnector][sendSubmission] send NPS submission for zReference [$zReference]")(retryCondition) {
      val myCorrelationId = correlationIdGenerator.correlationId
      httpClient
        .post(url"${appConfig.npsMonthlyReturnSubmissionService}/disa/$zReference/obligations/monthly")(HeaderCarrier())
        .setHeader(
          AUTHORIZATION          -> s"Bearer ${appConfig.npsMonthlyReturnBearerToken}",
          "correlationId"        -> myCorrelationId,
          "gov-uk-originator-id" -> appConfig.appName
        )
        .withBody(body)
        .execute[HttpResponse]
        .flatMap { response =>
          if (response.status == NO_CONTENT) {
            Future.unit
          } else {
            val detail = NpsErrorResponse.fromBody(response.body).fold("")(error => s" - ${error.summary}")
            Future.failed(
              UpstreamErrorResponse(s"NPS submission returned status [${response.status}]$detail", response.status)
            )
          }
        }
    }
}
