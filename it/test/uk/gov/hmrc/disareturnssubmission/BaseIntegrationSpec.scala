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

package uk.gov.hmrc.disareturnssubmission

import base.TestConstants

import com.github.tomakehurst.wiremock.client.WireMock.*
import org.mongodb.scala.ObservableFuture
import org.mongodb.scala.model.Filters
import org.scalatest.concurrent.*
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatest.*
import org.scalatestplus.mockito.MockitoSugar
import org.scalatestplus.play.guice.GuiceOneServerPerSuite
import play.api.Application
import play.api.http.HeaderNames.*
import play.api.http.MimeTypes.JSON
import play.api.http.Status.*
import play.api.inject.bind
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.libs.json.*
import play.api.libs.ws.WSClient
import play.api.test.DefaultAwaitTimeout
import play.api.test.Helpers.await
import uk.gov.hmrc.disareturnssubmission.services.TimeSource
import uk.gov.hmrc.disareturnssubmission.utils.Constants.*
import uk.gov.hmrc.disareturnssubmission.utils.{CorrelationIdGenerator, RequestUtils}
import uk.gov.hmrc.http.test.WireMockSupport
import uk.gov.hmrc.mongo.MongoComponent
import uk.gov.hmrc.play.audit.http.connector.DatastreamMetrics

import java.time.*
import scala.concurrent.*
import scala.reflect.ClassTag

trait BaseIntegrationSpec
    extends AnyWordSpec
    with Matchers
    with MockitoSugar
    with GuiceOneServerPerSuite
    with BeforeAndAfterEach
    with BeforeAndAfterAll
    with DefaultAwaitTimeout
    with ScalaFutures
    with IntegrationPatience
    with WireMockSupport
    with TestConstants
    with RequestUtils {

  private val monthlyReturnsCollectionName                   = "monthlyReturns"
  private val monthlyReturnFileUploadWorkItemsCollectionName = "monthlyReturnFileUploadWorkItems"

  protected val integrationTestNow: Instant                         = Instant.parse("2026-06-17T12:00:00Z")
  protected def clock: Clock                                        = Clock.fixed(integrationTestNow, ZoneOffset.UTC)
  protected def reportingWindowTimeSource: TimeSource               = _ => Future.successful(integrationTestNow)
  protected val testCorrelationId                                   = "test-correlation-id"
  protected val fixedCorrelationIdGenerator: CorrelationIdGenerator = new CorrelationIdGenerator {
    override def correlationId: String = testCorrelationId
  }

  override lazy val app: Application = new GuiceApplicationBuilder()
    .configure(config)
    .overrides(
      bind[Clock].toInstance(clock),
      bind[TimeSource].toInstance(reportingWindowTimeSource),
      bind[DatastreamMetrics].toInstance(DatastreamMetrics.disabled),
      bind[CorrelationIdGenerator].toInstance(fixedCorrelationIdGenerator)
    )
    .build()

  def config: Map[String, Any] =
    Map(
      "auditing.enabled"                                             -> false,
      "create-internal-auth-token-on-start"                          -> false,
      "monthly-return-submission-work-item-job.enabled"              -> false,
      "monthly-return-declaration-work-item-job.enabled"             -> false,
      "mongodb.uri"                                                  -> "mongodb://localhost:27017/disa-returns-submission-it",
      "mongodb.monthlyReturnTimeToLiveInDays"                        -> math.max(
        20L,
        Duration.between(integrationTestNow, Instant.now()).toDays + 20L
      ),
      "microservice.services.object-store.protocol"                  -> "http",
      "microservice.services.object-store.host"                      -> "localhost",
      "microservice.services.object-store.port"                      -> wireMockPort,
      "microservice.services.nps-monthly-return-submission.protocol" -> "http",
      "microservice.services.nps-monthly-return-submission.host"     -> "localhost",
      "microservice.services.nps-monthly-return-submission.port"     -> wireMockPort,
      "microservice.services.internal-auth.protocol"                 -> "http",
      "microservice.services.internal-auth.host"                     -> "localhost",
      "microservice.services.internal-auth.port"                     -> wireMockPort,
      "microservice.services.etmp.protocol"                          -> "http",
      "microservice.services.etmp.host"                              -> "localhost",
      "microservice.services.etmp.port"                              -> wireMockPort,
      "http-verbs.retries.intervals"                                 -> Seq("1ms", "1ms", "1ms")
    )

  protected def inject[T: ClassTag]: T =
    app.injector.instanceOf[T]

  implicit val ws: WSClient                       = inject[WSClient]
  implicit val executionContext: ExecutionContext = inject[ExecutionContext]

  override protected def beforeEach(): Unit = {
    super.beforeEach()
    stubInternalAuth()
    clearMongoCollections()
  }

  protected def stubInternalAuth(): Unit = {
    stubFor(
      post(urlEqualTo("/internal-auth/auth"))
        .withHeader(AUTHORIZATION, equalTo(validInternalAuthToken))
        .willReturn(
          aResponse()
            .withStatus(OK)
            .withHeader(CONTENT_TYPE, JSON)
            .withBody("""{"retrievals":{}}""")
        )
    )

    stubFor(
      post(urlEqualTo("/internal-auth/auth"))
        .withHeader(AUTHORIZATION, equalTo(invalidInternalAuthToken))
        .willReturn(aResponse().withStatus(UNAUTHORIZED))
    )

    stubFor(
      post(urlEqualTo("/internal-auth/auth"))
        .withHeader(AUTHORIZATION, equalTo(forbiddenInternalAuthToken))
        .willReturn(aResponse().withStatus(FORBIDDEN))
    )

    stubFor(
      post(urlEqualTo("/internal-auth/auth"))
        .atPriority(10)
        .willReturn(aResponse().withStatus(UNAUTHORIZED))
    )
  }

  def serviceUrl(path: String): String = s"http://localhost:$port$path"

  protected val nilReturnFalseRequest: JsObject = Json.obj(nilReturnFieldName -> false)

  def clearMongoCollections(): Unit = {
    val database = inject[MongoComponent].database

    Seq(
      monthlyReturnsCollectionName,
      monthlyReturnFileUploadWorkItemsCollectionName,
      MONTHLY_RETURN_SUBMISSION_WORK_ITEMS_COLLECTION_NAME,
      MONTHLY_RETURN_DECLARATION_WORK_ITEMS_COLLECTION_NAME,
      "testOverrides"
    )
      .foreach { collectionName =>
        await(
          database
            .getCollection(collectionName)
            .deleteMany(Filters.empty())
            .toFuture()
        )
      }
  }
}
