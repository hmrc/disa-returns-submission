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

package uk.gov.hmrc.disareturnssubmission.models.errors

import play.api.libs.functional.syntax.*
import play.api.libs.json.*
import uk.gov.hmrc.disareturnssubmission.models.enums.HipOrigin

import scala.util.Try

final case class NpsFailure(code: String, reason: String)

object NpsFailure {
  implicit val format: OFormat[NpsFailure] = Json.format[NpsFailure]

  private[models] val hipReads: Reads[NpsFailure] = (
    (__ \ "type").read[String] and
      (__ \ "reason").read[String]
  )(NpsFailure.apply)
}

final case class NpsErrorResponse(failures: Seq[NpsFailure], origin: Option[HipOrigin] = None) {
  def summary: String = failures.map(f => s"${f.code}: ${f.reason}").mkString("; ")
}

object NpsErrorResponse {

  // 400 & 422
  private val failuresReads: Reads[NpsErrorResponse] =
    (__ \ "failures").read[Seq[NpsFailure]].map(NpsErrorResponse(_))

  // 403
  private val singleReads: Reads[NpsErrorResponse] =
    NpsFailure.format.map(failure => NpsErrorResponse(Seq(failure)))

  // 503
  private val hipReads: Reads[NpsErrorResponse] = (
    (__ \ "origin").readNullable[HipOrigin] and
      (__ \ "response" \ "failures").read(Reads.seq(NpsFailure.hipReads))
  )((origin, failures) => NpsErrorResponse(failures, origin))

  implicit val reads: Reads[NpsErrorResponse] = hipReads orElse failuresReads orElse singleReads

  def fromBody(body: String): Option[NpsErrorResponse] =
    Try(Json.parse(body)).toOption.flatMap(_.asOpt[NpsErrorResponse])
}
