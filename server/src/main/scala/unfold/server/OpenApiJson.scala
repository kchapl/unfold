package unfold.server

import sttp.apispec.*
import sttp.apispec.openapi.*

// Serialises the Tapir OpenAPI model to JSON with uPickle's AST.
// The project does not use openapi-circe-yaml because Circe is allowed only in
// mcp (ADR-0007). scripts/openapi_diff.py reads JSON with PyYAML.
private[server] object OpenApiJson {
  def render(document: OpenAPI): String =
    ujson.write(toJson(document), indent = 2) + "\n"

  private def toJson(value: Any): ujson.Value =
    value match {
      case null                 => ujson.Null
      case text: String         => ujson.Str(text)
      case flag: Boolean        => ujson.Bool(flag)
      case number: Int          => ujson.Num(number)
      case number: Long         => ujson.Num(number.toDouble)
      case number: Double       => ujson.Num(number)
      case number: Float        => ujson.Num(number.toDouble)
      case number: BigDecimal   => ujson.Num(number.toDouble)
      case option: Option[?]    => option.map(toJson).getOrElse(ujson.Null)
      case Left(value)          => toJson(value)
      case Right(value)         => toJson(value)
      case responses: Responses =>
        val entries = responses.responses.iterator.map { case (key, response) =>
          responseKey(key) -> toJson(response)
        }
        ujson.Obj.from(entries.toSeq)
      case item: PathItem =>
        val fields        = productFields(item)
        val fieldsWithRef = item.ref match {
          case Some(reference) => fields :+ ("$ref" -> reference.$ref)
          case None            => fields
        }
        ujson.Obj.from(fieldsWithRef.map { case (name, fieldValue) =>
          name -> toJson(fieldValue)
        })
      case paths: Paths =>
        ujson.Obj.from(paths.pathItems.iterator.map { case (path, item) =>
          path -> toJson(item)
        }.toSeq)
      case schemaType: SchemaType          => ujson.Str(schemaType.value)
      case parameterIn: ParameterIn        => ujson.Str(parameterIn.value)
      case parameterStyle: ParameterStyle  => ujson.Str(parameterStyle.toString)
      case pattern: Pattern                => ujson.Str(pattern.value)
      case extension: ExtensionValue       => ujson.Str(extension.value)
      case single: ExampleSingleValue      => toJson(single.value)
      case multiple: ExampleMultipleValue  => ujson.Arr.from(multiple.values.map(toJson))
      case map: scala.collection.Map[?, ?] =>
        ujson.Obj.from(map.iterator.map { case (key, mapValue) =>
          keyString(key) -> toJson(mapValue)
        }.toSeq)
      case iterable: Iterable[?] =>
        ujson.Arr.from(iterable.iterator.map(toJson).toSeq)
      case array: Array[?] =>
        ujson.Arr.from(array.iterator.map(toJson).toSeq)
      case product: Product =>
        ujson.Obj.from(productFields(product).map { case (name, fieldValue) =>
          name -> toJson(fieldValue)
        })
      case other =>
        throw new IllegalArgumentException(
          s"Unsupported OpenAPI value type: ${other.getClass.getName}"
        )
    }

  private def productFields(product: Product): List[(String, Any)] =
    product.productElementNames
      .zip(product.productIterator)
      .toList
      .flatMap { case (name, fieldValue) =>
        if isEmpty(fieldValue) then None
        else Some((fieldName(name), fieldValue))
      }

  private def fieldName(name: String): String =
    name match {
      case "ref" => "$ref"
      case other => other
    }

  private def isEmpty(value: Any): Boolean =
    value match {
      case None                            => true
      case Some(_)                         => false
      case map: scala.collection.Map[?, ?] => map.isEmpty
      case iterable: Iterable[?]           => iterable.isEmpty
      case _                               => false
    }

  private def responseKey(key: ResponsesKey): String =
    key match {
      case code: ResponsesCodeKey   => code.code.toString
      case range: ResponsesRangeKey => s"${range.range}XX"
      case _                        => "default"
    }

  private def keyString(key: Any): String =
    key match {
      case text: String      => text
      case key: ResponsesKey => responseKey(key)
      case pattern: Pattern  => pattern.value
      case other             => other.toString
    }
}
